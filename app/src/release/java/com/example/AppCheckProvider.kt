package com.example

import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

internal fun katkatAppCheckProvider() = PlayIntegrityAppCheckProviderFactory.getInstance()
