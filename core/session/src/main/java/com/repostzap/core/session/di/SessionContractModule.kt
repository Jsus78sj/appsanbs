package com.repostzap.core.session.di

import com.repostzap.core.session.ConnectivityManagerNetworkMonitor
import com.repostzap.core.session.InMemorySessionStateRepository
import com.repostzap.core.session.NetworkMonitor
import com.repostzap.core.session.SessionStateRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SessionContractModule {
    @Binds
    @Singleton
    abstract fun bindSessionStateRepository(
        impl: InMemorySessionStateRepository,
    ): SessionStateRepository

    @Binds
    @Singleton
    abstract fun bindNetworkMonitor(
        impl: ConnectivityManagerNetworkMonitor,
    ): NetworkMonitor
}
