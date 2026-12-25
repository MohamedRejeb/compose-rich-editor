package com.mohamedrejeb.richeditor.sample.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import com.mohamedrejeb.richeditor.sample.common.probe.BlocksProbe
import platform.Foundation.NSUserDefaults
import platform.UIKit.*

@Suppress("unused", "FunctionName")
fun MainViewController(): UIViewController {
    return ComposeUIViewController {
        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            // simctl launch ... -probe "rtl=1&font=2"
            val args = NSUserDefaults.standardUserDefaults.stringForKey("probe")
            if (args != null) BlocksProbe(args, log = ::probeLog) else App()
        }
    }
}

/** A simulator writes to the disk of the Mac, so the lines are there to read after a test. */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
private fun probeLog(line: String) {
    println(line)
    val file = platform.posix.fopen("/tmp/blocks-probe/log.txt", "a") ?: return
    platform.posix.fputs(line + "\n", file)
    platform.posix.fclose(file)
}
