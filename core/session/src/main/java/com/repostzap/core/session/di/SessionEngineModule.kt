package com.repostzap.core.session.di

import com.repostzap.core.session.engine.AndroidWebViewScriptBridge
import com.repostzap.core.session.engine.FakeDemoSessionEngine
import com.repostzap.core.session.engine.RepostSessionEngine
import com.repostzap.core.session.engine.SessionChecker
import com.repostzap.core.session.engine.TikTokWebViewSessionEngine
import com.repostzap.core.session.engine.WebViewScriptBridge
import com.repostzap.core.session.host.RestorableSessionHost
import com.repostzap.core.session.host.SessionWebViewHost
import com.repostzap.core.session.pacing.CoroutinePacingSleeper
import com.repostzap.core.session.pacing.PacingSleeper
import com.repostzap.core.session.selectors.AssetWithRemoteDomSelectorProvider
import com.repostzap.core.session.selectors.DomSelectorProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class SessionIoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DemoSessionEngineQualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LiveSessionEngineQualifier

@Module
@InstallIn(SingletonComponent::class)
object SessionProvidersModule {
    @Provides
    @SessionIoDispatcher
    fun provideSessionIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    fun provideSessionJson(): Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SessionEngineBindingsModule {
    @Binds
    @Singleton
    abstract fun bindDomSelectorProvider(
        impl: AssetWithRemoteDomSelectorProvider,
    ): DomSelectorProvider

    @Binds
    @Singleton
    abstract fun bindPacingSleeper(
        impl: CoroutinePacingSleeper,
    ): PacingSleeper

    @Binds
    @Singleton
    abstract fun bindWebViewScriptBridge(
        impl: AndroidWebViewScriptBridge,
    ): WebViewScriptBridge

    @Binds
    @Singleton
    @DemoSessionEngineQualifier
    abstract fun bindDemoSessionEngine(
        impl: FakeDemoSessionEngine,
    ): RepostSessionEngine

    @Binds
    @Singleton
    @LiveSessionEngineQualifier
    abstract fun bindLiveSessionEngine(
        impl: TikTokWebViewSessionEngine,
    ): RepostSessionEngine

    @Binds
    @Singleton
    abstract fun bindSessionChecker(
        impl: TikTokWebViewSessionEngine,
    ): SessionChecker

    @Binds
    @Singleton
    abstract fun bindRestorableSessionHost(
        impl: SessionWebViewHost,
    ): RestorableSessionHost
}
