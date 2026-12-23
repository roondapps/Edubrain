package com.edubrain.mobile.braincore.dispatcher

import android.content.Context
import com.edubrain.mobile.ai.ContextManager
import com.edubrain.mobile.ai.ConversationManager
import com.edubrain.mobile.ai.LlamaCppInferenceEngine
import com.edubrain.mobile.ai.LocalInferenceEngine
import com.edubrain.mobile.ai.ModelManager
import com.edubrain.mobile.database.AppDatabase
import java.io.File

class DispatcherContainer private constructor(context: Context) {
    val database = AppDatabase.get(context)
    val inferenceEngine: LocalInferenceEngine = LlamaCppInferenceEngine(context.applicationContext)
    val modelManager = ModelManager(File(context.filesDir, "models"))
    val conversationManager = ConversationManager(database.conversationDao())
    val contextManager = ContextManager()
    val router = DispatcherModelRouter(
        modelManager = modelManager,
        inferenceEngine = inferenceEngine,
        resources = DispatcherResourceManager(context.applicationContext),
    )
    val memoryManager = DispatcherMemoryManager(database.dispatcherMemoryDao())
    val executionEngine = DispatcherExecutionEngine(
        intentEngine = IndonesianIntentEngine(),
        planner = StructuredTaskPlanner(),
        queueFactory = ::PriorityTaskQueue,
        router = router,
        contextManager = DispatcherContextManager(),
        memoryManager = memoryManager,
        validator = DefaultResultValidator(),
        taskDao = database.dispatcherDao(),
        conversationManager = conversationManager,
    )

    companion object {
        @Volatile
        private var instance: DispatcherContainer? = null

        fun get(context: Context): DispatcherContainer =
            instance ?: synchronized(this) {
                instance ?: DispatcherContainer(context.applicationContext).also { instance = it }
            }
    }
}
