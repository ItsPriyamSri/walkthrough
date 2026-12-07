#include <jni.h>
#include "llama.h"
#include "mtmd.h"
#include "mtmd-helper.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <unordered_map>
#include <vector>

namespace {
constexpr int kContext = 4096;
constexpr int kBatch = 256;
constexpr size_t kMaxImageBytes = 12 * 1024 * 1024;
constexpr uint64_t kMaxImagePixels = 12 * 1024 * 1024;
constexpr size_t kMaxOutputBytes = 256 * 1024;
using Clock = std::chrono::steady_clock;

// Only our own fixed messages may cross JNI; upstream exception text may contain
// model paths, prompt fragments, or generated tokens.
struct SafeError : std::runtime_error {
    using std::runtime_error::runtime_error;
};
struct Request {
    std::atomic<bool> cancelled{false};
    const Clock::time_point deadline = Clock::now() + std::chrono::seconds(120);
    bool stopped() const {
        return cancelled.load(std::memory_order_relaxed) || Clock::now() >= deadline;
    }
    void check() const {
        if (cancelled.load(std::memory_order_relaxed)) {
            throw SafeError("On-device generation was cancelled.");
        }
        if (Clock::now() >= deadline) {
            throw SafeError("On-device generation timed out. Try a shorter request.");
        }
    }
};
std::mutex requestsMutex;
std::unordered_map<jlong, std::shared_ptr<Request>> requests;
jlong nextRequest = 1;
std::mutex inferenceMutex;
std::once_flag backendOnce;

void discardLog(ggml_log_level, const char *, void *) {}
bool abortDecode(void * data) { return static_cast<Request *>(data)->stopped(); }
bool loadProgress(float, void * data) { return !abortDecode(data); }
// Ask to observe every graph node. Returning false after a node stops vision
// evaluation. The caller checks Request before using any resulting embeddings.
bool visionEval(ggml_tensor *, bool ask, void * data) {
    return ask || !abortDecode(data);
}

std::shared_ptr<Request> getRequest(jlong id) {
    std::lock_guard<std::mutex> lock(requestsMutex);
    auto it = requests.find(id);
    if (it == requests.end()) throw SafeError("Invalid on-device request.");
    return it->second;
}

void throwJava(JNIEnv * env, const char * message) {
    if (env->ExceptionCheck()) return;
    jclass cls = env->FindClass("java/lang/RuntimeException");
    if (cls) env->ThrowNew(cls, message);
}

std::vector<unsigned char> readBytes(JNIEnv * env, jbyteArray array, size_t maxBytes) {
    if (!array) throw SafeError("Missing on-device input.");
    const jsize size = env->GetArrayLength(array);
    if (size <= 0 || static_cast<size_t>(size) > maxBytes) {
        throw SafeError("On-device input is empty or too large.");
    }
    std::vector<unsigned char> result(static_cast<size_t>(size));
    env->GetByteArrayRegion(array, 0, size, reinterpret_cast<jbyte *>(result.data()));
    if (env->ExceptionCheck()) throw SafeError("Unable to read on-device input.");
    return result;
}

std::string readString(JNIEnv * env, jbyteArray array, size_t maxBytes) {
    const auto bytes = readBytes(env, array, maxBytes);
    if (std::find(bytes.begin(), bytes.end(), 0) != bytes.end()) {
        throw SafeError("On-device input contains an unsupported character.");
    }
    return std::string(bytes.begin(), bytes.end());
}

using Model = std::unique_ptr<llama_model, decltype(&llama_model_free)>;
using Context = std::unique_ptr<llama_context, decltype(&llama_free)>;
using Sampler = std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)>;

// Bounded whitespace prevents wasting the small model's output budget on indentation.
constexpr const char * kJsonRules = R"gbnf(
value ::= object | array | string | number | ("true" | "false" | "null") ws
object ::= "{" ws (string ":" ws value ("," ws string ":" ws value)*)? "}" ws
array ::= "[" ws (value ("," ws value)*)? "]" ws
string ::= "\"" ([^"\\\x7F\x00-\x1F] | "\\" (["\\/bfnrt] | "u" [0-9a-fA-F]{4}))* "\"" ws
number ::= "-"? ("0" | [1-9] [0-9]{0,15}) ("." [0-9]+)? ([eE] [-+]? [0-9]{1,16})? ws
ws ::= [ \t\n\r]{0,8}
)gbnf";

std::string outputGrammar(int schema, const std::string & workfileGrammar) {
    std::string root;
    switch (schema) {
        case 0: root = "root ::= ws object\n"; break;
        case 1: root = R"gbnf(
root ::= ws "{" ws "\"objectName\"" ws ":" ws string "," ws "\"materials\"" ws ":" ws nullable "," ws "\"marks\"" ws ":" ws nullable "," ws "\"condition\"" ws ":" ws nullable "," ws "\"notVisible\"" ws ":" ws strings "}" ws
nullable ::= string | "null" ws
strings ::= "[" ws (string ("," ws string)*)? "]" ws
)gbnf"; break;
        case 2:
            if (workfileGrammar.empty()) throw SafeError("Missing workfile structure.");
            root = workfileGrammar;
            break;
        default: throw SafeError("Invalid on-device output schema.");
    }
    return root + kJsonRules;
}

std::string generate(Request & request, const std::string & directory,
                     const std::string & prompt, const std::vector<unsigned char> & jpeg,
                     int maxTokens, int schema, const std::string & workfileGrammar) {
    const auto grammarText = outputGrammar(schema, workfileGrammar);
    // Kotlin owns the normal serialization. try_lock also protects against an
    // accidental direct JNI caller without an uninterruptible native queue.
    std::unique_lock<std::mutex> inferenceLock(inferenceMutex, std::try_to_lock);
    if (!inferenceLock.owns_lock()) throw SafeError("The on-device engine is busy.");
    request.check();
    std::call_once(backendOnce, [] {
        llama_log_set(discardLog, nullptr);
        ggml_log_set(discardLog, nullptr);
        mtmd_helper_log_set(discardLog, nullptr);
        llama_backend_init();
    });
    const int threads = static_cast<int>(std::max(1u, std::min(4u, std::thread::hardware_concurrency())));
    auto modelParams = llama_model_default_params();
    modelParams.n_gpu_layers = 0;
    modelParams.load_mode = LLAMA_LOAD_MODE_MMAP;
    modelParams.progress_callback = loadProgress;
    modelParams.progress_callback_user_data = &request;
    Model model(llama_model_load_from_file((directory + "/model.gguf").c_str(), modelParams), llama_model_free);
    request.check();
    if (!model) throw SafeError("Unable to load the on-device language model. Download it again.");

    auto visionParams = mtmd_context_params_default();
    visionParams.use_gpu = false;
    visionParams.n_threads = threads;
    visionParams.print_timings = false;
    visionParams.warmup = false;
    visionParams.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_DISABLED;
    visionParams.cb_eval = visionEval;
    visionParams.cb_eval_user_data = &request;
    visionParams.progress_callback = loadProgress;
    visionParams.progress_callback_user_data = &request;
    mtmd::context_ptr vision(mtmd_init_from_file((directory + "/mmproj.gguf").c_str(), model.get(), visionParams));
    request.check();
    if (!vision || !mtmd_support_vision(vision.get())) {
        throw SafeError("Unable to load the on-device vision projector. Download it again.");
    }

    mtmd::bitmap_ptr bitmap;
    if (!jpeg.empty()) {
        // Only accept JPEG, and inspect dimensions BEFORE allocating decoded RGB.
        if (jpeg.size() < 3 || jpeg[0] != 0xff || jpeg[1] != 0xd8 || jpeg[2] != 0xff) {
            throw SafeError("The on-device engine requires a JPEG image.");
        }
        const auto options = mtmd_helper_init_opt_default();
        mtmd_helper_media_meta meta{};
        if (mtmd_helper_get_media_meta(jpeg.data(), jpeg.size(), options, &meta) != 0 ||
            meta.type != MTMD_HELPER_MEDIA_TYPE_IMAGE || !meta.width || !meta.height ||
            meta.width > 8192 || meta.height > 8192 ||
            static_cast<uint64_t>(meta.width) * meta.height > kMaxImagePixels) {
            throw SafeError("The image is invalid or too large. Resize it and try again.");
        }
        const auto decoded = mtmd_helper_bitmap_init_from_buf(vision.get(), jpeg.data(), jpeg.size(), false, options);
        bitmap.reset(decoded.bitmap);
        mtmd_helper::video_ptr unexpectedVideo(decoded.video_ctx);
        request.check();
        if (!bitmap || unexpectedVideo || mtmd_bitmap_is_audio(bitmap.get())) {
            throw SafeError("Unable to decode the JPEG image.");
        }
    }

    // Use llama.cpp's SmolVLM template, NOT ChatML. It supplies <|im_start|>
    // once, User:/Assistant: roles and <end_of_utterance>. Split its sentinel
    // content into mtmd parts so user text cannot inject special/media tokens.
    constexpr const char * sentinel = "WALKTHROUGH_USER_CONTENT";
    const llama_chat_message messages[] = {{"user", sentinel}};
    std::vector<char> formatted(1024);
    int length = llama_chat_apply_template("smolvlm", messages, 1, true, formatted.data(), static_cast<int>(formatted.size()));
    if (length <= 0 || length >= static_cast<int>(formatted.size())) {
        throw SafeError("Unable to prepare the on-device chat template.");
    }
    const std::string chat(formatted.data(), static_cast<size_t>(length));
    const size_t split = chat.find(sentinel);
    if (split == std::string::npos) throw SafeError("Unable to prepare the on-device chat template.");
    const std::string prefix = chat.substr(0, split);
    const std::string suffix = chat.substr(split + std::char_traits<char>::length(sentinel));
    // SmolVLM is trained on user/assistant turns; keep the JSON instruction in
    // the user turn instead of inventing an unsupported system-role format.
    const std::string content = (bitmap ? "\n" : "") + prompt +
        "\nReturn only a JSON object matching the requested fields. Do not use markdown.";
    const mtmd_input_text prefixText{prefix.c_str(), prefix.size(), false, true};
    const mtmd_input_text userText{content.c_str(), content.size(), false, false};
    const mtmd_input_text suffixText{suffix.c_str(), suffix.size(), false, true};
    std::vector<mtmd_input_part> parts{{&prefixText, nullptr}};
    if (bitmap) parts.push_back({nullptr, bitmap.get()});
    parts.push_back({&userText, nullptr});
    parts.push_back({&suffixText, nullptr});
    std::vector<const mtmd_input_part *> partPointers;
    for (const auto & part : parts) partPointers.push_back(&part);
    mtmd::input_chunks_ptr chunks(mtmd_input_chunks_init());
    if (!chunks || mtmd_tokenize_from_parts(vision.get(), chunks.get(), partPointers.data(), partPointers.size(), false) != 0) {
        request.check();
        throw SafeError("Unable to prepare the on-device prompt and image.");
    }
    request.check();
    const auto contextSize = static_cast<uint32_t>(std::min(kContext, llama_model_n_ctx_train(model.get())));
    const size_t promptTokens = mtmd_helper_get_n_tokens(chunks.get());
    const llama_pos promptPositions = mtmd_helper_get_n_pos(chunks.get());
    if (contextSize == 0 || promptTokens == 0 || promptPositions <= 0 ||
        promptTokens + static_cast<size_t>(maxTokens) > contextSize ||
        static_cast<uint64_t>(promptPositions) + maxTokens > contextSize) {
        throw SafeError("The prompt and image exceed the on-device context. Use less text or a smaller image.");
    }
    auto contextParams = llama_context_default_params();
    contextParams.n_ctx = contextSize;
    contextParams.n_batch = kBatch;
    contextParams.n_ubatch = kBatch;
    contextParams.n_threads = threads;
    contextParams.n_threads_batch = threads;
    contextParams.offload_kqv = false;
    contextParams.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_DISABLED;
    contextParams.abort_callback = abortDecode;
    contextParams.abort_callback_data = &request;
    contextParams.no_perf = true;
    Context context(llama_init_from_model(model.get(), contextParams), llama_free);
    request.check();
    if (!context) throw SafeError("Unable to allocate the on-device context. Close other apps and retry.");

    llama_pos position = 0;
    const size_t chunkCount = mtmd_input_chunks_size(chunks.get());
    for (size_t i = 0; i < chunkCount; ++i) {
        request.check();
        const auto * chunk = mtmd_input_chunks_get(chunks.get(), i);
        int result;
        if (mtmd_input_chunk_get_type(chunk) == MTMD_INPUT_CHUNK_TYPE_IMAGE) {
            result = mtmd_encode_chunk(vision.get(), chunk);
            // A cancelled scheduler evaluation must never be used as embeddings.
            request.check();
            if (result == 0) {
                result = mtmd_helper_decode_image_chunk(vision.get(), context.get(), chunk,
                    mtmd_get_output_embd(vision.get()), position, 0, kBatch, &position, nullptr, nullptr);
            }
        } else {
            result = mtmd_helper_eval_chunk_single(vision.get(), context.get(), chunk,
                position, 0, kBatch, i + 1 == chunkCount, &position);
        }
        request.check();
        if (result != 0) throw SafeError("On-device prompt evaluation failed.");
    }

    const llama_vocab * vocab = llama_model_get_vocab(model.get());
    auto samplerParams = llama_sampler_chain_default_params();
    samplerParams.no_perf = true;
    Sampler sampler(llama_sampler_chain_init(samplerParams), llama_sampler_free);
    Sampler grammar(llama_sampler_init_grammar(vocab, grammarText.c_str(), "root"), llama_sampler_free);
    Sampler greedy(llama_sampler_init_greedy(), llama_sampler_free);
    if (!sampler || !grammar || !greedy) throw SafeError("Unable to prepare JSON generation.");
    llama_sampler_chain_add(sampler.get(), grammar.release());
    llama_sampler_chain_add(sampler.get(), greedy.release());
    std::unique_ptr<llama_batch_ext, decltype(&llama_batch_ext_free)> batch(
        llama_batch_ext_init(context.get()), llama_batch_ext_free);
    if (!batch) throw SafeError("Unable to allocate the on-device token batch.");
    std::string output;
    for (int generated = 0; generated < maxTokens; ++generated) {
        request.check();
        // The chain applies the grammar BEFORE greedy selection. sample() also
        // accepts the token exactly once; do not separately call accept().
        llama_token token = llama_sampler_sample(sampler.get(), context.get(), -1);
        request.check();
        if (llama_vocab_is_eog(vocab, token)) {
            if (output.empty()) throw SafeError("The on-device model returned no JSON.");
            return output;
        }
        std::vector<char> piece(256);
        int count = llama_token_to_piece(vocab, token, piece.data(), static_cast<int>(piece.size()), 0, false);
        if (count < 0) {
            if (count < -static_cast<int>(kMaxOutputBytes)) throw SafeError("On-device output is too large.");
            piece.resize(static_cast<size_t>(-count));
            count = llama_token_to_piece(vocab, token, piece.data(), static_cast<int>(piece.size()), 0, false);
        }
        if (count < 0 || output.size() + static_cast<size_t>(count) > kMaxOutputBytes) {
            throw SafeError("On-device output is too large.");
        }
        output.append(piece.data(), static_cast<size_t>(count));
        // Positions are explicit, and the full generation budget was reserved
        // before prefill. No context shifting or silent truncation is performed.
        llama_batch_ext_clear(batch.get());
        const int index = llama_batch_ext_add_token(batch.get(), 0, token);
        if (index < 0 || !llama_batch_ext_set_pos(batch.get(), index, &position) ||
            !llama_batch_ext_set_output_logits(batch.get(), index, true)) {
            throw SafeError("Unable to prepare the on-device token batch.");
        }
        const int result = llama_process(context.get(), LLAMA_PROCESS_TYPE_DECODE, batch.get());
        request.check();
        if (result != 0) throw SafeError("On-device generation failed.");
        ++position;
    }
    throw SafeError("The on-device output limit was reached. Request fewer fields or a shorter response.");
}
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_app_walkthrough_ai_LlamaEngine_nativeCreateRequest(JNIEnv * env, jobject) {
    try {
        auto request = std::make_shared<Request>();
        std::lock_guard<std::mutex> lock(requestsMutex);
        // No raw pointer crosses JNI. Stale cancellation cannot touch a freed request.
        if (nextRequest == INT64_MAX) throw SafeError("Unable to start an on-device request.");
        const jlong id = nextRequest++;
        requests.emplace(id, std::move(request));
        return id;
    } catch (...) {
        throwJava(env, "Unable to start an on-device request.");
        return 0;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_app_walkthrough_ai_LlamaEngine_nativeCancel(JNIEnv * env, jobject, jlong id) {
    try {
        std::lock_guard<std::mutex> lock(requestsMutex);
        const auto it = requests.find(id);
        if (it != requests.end()) it->second->cancelled.store(true, std::memory_order_relaxed);
    } catch (...) { throwJava(env, "Unable to cancel the on-device request."); }
}

extern "C" JNIEXPORT void JNICALL
Java_app_walkthrough_ai_LlamaEngine_nativeDestroyRequest(JNIEnv * env, jobject, jlong id) {
    try {
        std::lock_guard<std::mutex> lock(requestsMutex);
        requests.erase(id);
    } catch (...) { throwJava(env, "Unable to release the on-device request."); }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_app_walkthrough_ai_LlamaEngine_nativeGenerate(JNIEnv * env, jobject, jlong id,
        jbyteArray directoryBytes, jbyteArray promptBytes, jbyteArray imageBytes, jint maxTokens, jint schema, jbyteArray grammarBytes) {
    try {
        const auto request = getRequest(id);
        request->check();
        if (maxTokens < 1 || maxTokens > 1024) throw SafeError("Invalid on-device output budget.");
        const std::string directory = readString(env, directoryBytes, 16 * 1024);
        const std::string prompt = readString(env, promptBytes, 32 * 1024);
        const auto image = imageBytes ? readBytes(env, imageBytes, kMaxImageBytes) : std::vector<unsigned char>{};
        const auto grammar = grammarBytes ? readString(env, grammarBytes, 64 * 1024) : std::string{};
        const auto output = generate(*request, directory, prompt, image, maxTokens, schema, grammar);
        request->check();
        // Use standard UTF-8 bytes, not JNI modified UTF-8 (which corrupts emoji
        // and non-BMP text). Kotlin decodes only after all token pieces are joined.
        auto result = env->NewByteArray(static_cast<jsize>(output.size()));
        if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(output.size()), reinterpret_cast<const jbyte *>(output.data()));
        return result;
    } catch (const SafeError & error) {
        throwJava(env, error.what());
    } catch (const std::bad_alloc &) {
        throwJava(env, "Not enough memory for on-device generation. Close other apps and retry.");
    } catch (...) {
        throwJava(env, "On-device generation failed. Check the model files and retry.");
    }
    return nullptr;
}
