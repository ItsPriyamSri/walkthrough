package app.walkthrough

import android.app.Application
import app.walkthrough.ai.WorkfileDraft
import app.walkthrough.ai.CloudConfig
import app.walkthrough.ai.LlamaEngine
import app.walkthrough.ai.ModelBackend
import app.walkthrough.ai.ModelRouter
import app.walkthrough.ai.ModelStore
import app.walkthrough.ai.ModelState
import kotlinx.coroutines.flow.first
import app.walkthrough.data.LocalStore
import app.walkthrough.data.Repo
import com.google.firebase.FirebaseApp

class WalkthroughApp : Application() {

    lateinit var repo: Repo
        private set
    lateinit var localStore: LocalStore
        private set

    val modelStore by lazy { ModelStore(this) }
    private val localBackend by lazy {
        object : ModelBackend {
            override val modelName = "SmolVLM-500M-Instruct-Q8_0"
            private val engine = LlamaEngine(modelStore.directory)
            override suspend fun generate(prompt: String, image: ByteArray?, maxTokens: Int, workfile: WorkfileDraft?): String =
                engine.generate(prompt, image, minOf(maxTokens, 1024),
                    if (image == null) LlamaEngine.OutputSchema.WORKFILE else LlamaEngine.OutputSchema.CARD, workfile)
        }
    }
    val modelRouter by lazy {
        ModelRouter(local = {
            modelStore.state.first { it != ModelState.Checking }
            if (modelStore.isReady()) localBackend else null
        }, cloud = CloudConfig.backend())
    }

    override fun onCreate() {
        super.onCreate()
        FirebaseApp.initializeApp(this)
        installAppCheck() // src/debug: debug provider, src/release: Play Integrity
        repo = Repo()
        localStore = LocalStore(this)
    }
}
