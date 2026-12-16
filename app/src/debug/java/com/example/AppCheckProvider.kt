package com.example

import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

// Firebase still rejects the device until its debug token is registered.
internal fun katkatAppCheckProvider() = DebugAppCheckProviderFactory.getInstance()
