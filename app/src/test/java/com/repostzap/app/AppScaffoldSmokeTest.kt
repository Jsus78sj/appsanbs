package com.repostzap.app

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AppScaffoldSmokeTest {
    @Test
    fun packageIdentity_isConsistent() {
        assertThat(RepostZapApp::class.java.packageName).isEqualTo("com.repostzap.app")
    }
}
