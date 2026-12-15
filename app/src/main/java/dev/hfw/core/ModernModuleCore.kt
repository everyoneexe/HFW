package dev.hfw.core

import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface


/** The lifecycle and methods shared by the real API 101 and 102 module entries. */
abstract class ModernModuleCore : XposedModule() {
    @Volatile
    private var systemServerClassLoader: ClassLoader? = null

    @Volatile
    internal var isSystemServerProcess: Boolean = false

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        isSystemServerProcess = param.isSystemServer
        log(android.util.Log.INFO, TAG, "Modern module loaded in ${param.processName}; API ${apiVersion}")
        Runtime.apiVersion = apiVersion
        initializeOptionalLayer(this)
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (android.os.Build.VERSION.SDK_INT >= 34 || isSystemServerProcess || !param.isFirstPackage ||
            param.packageName == dev.hfw.Identity.PACKAGE || param.packageName == "android" || param.packageName == "system"
        ) return
        try {
            val installed = LegacyIconHooks.install(param.classLoader, ModernHookBackend(this, LinkedHashMap()), param.packageName)
            log(android.util.Log.INFO, dev.hfw.Identity.TAG, "Legacy icon hooks installed in ${param.packageName}: $installed")
        } catch (t: Throwable) {
            log(android.util.Log.ERROR, dev.hfw.Identity.TAG, "Failed to install legacy icon hooks in ${param.packageName}", t)
        }
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        systemServerClassLoader = param.classLoader
        try {
            LauncherHook.install(param.classLoader, ModernHookBackend(this, LinkedHashMap()))
        } catch (t: Throwable) {
            log(android.util.Log.ERROR, dev.hfw.Identity.TAG, "Failed to install LauncherHook on startup", t)
        }
    }

    protected open fun initializeOptionalLayer(module: ModernModuleCore) = Unit

    internal fun reinstallAfterHotReload(
        classLoader: ClassLoader? = null,
        fallbackHandles: MutableMap<java.lang.reflect.Executable, HookHandle> = LinkedHashMap()
    ): Boolean {
        val loader = classLoader ?: requireSystemServerClassLoader()
        return LauncherHook.install(loader, ModernHookBackend(this, fallbackHandles))
    }

    internal fun requireSystemServerClassLoader(): ClassLoader =
        systemServerClassLoader
            ?: Thread.currentThread().contextClassLoader
            ?: ClassLoader.getSystemClassLoader()

    internal fun resumeAfterHotReload() {
        LauncherHook.resumeAfterHotReload()
    }

    companion object {
        private const val TAG = dev.hfw.Identity.TAG

        internal fun invokeHookCallback(
            chain: XposedInterface.Chain,
            callback: HookCallback
        ): Any? {
            val arguments = ChainArguments(chain.args, chain.executable)
            val shared = HookParam(chain.thisObject, arguments) {
                chain.proceed(arguments.toTypedArray())
            }
            callback.before(shared)
            if (!shared.hasResult) {
                val originalResult = chain.proceed(arguments.toTypedArray())
                shared.result = originalResult
            }
            callback.after(shared)
            return shared.result
        }
    }
}
