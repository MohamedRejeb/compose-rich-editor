package com.mohamedrejeb.richeditor.sample.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import com.mohamedrejeb.richeditor.sample.common.probe.BlocksProbe
import platform.Foundation.NSUserDefaults
import com.mohamedrejeb.richeditor.model.separateBlocksAfterInput
import platform.Foundation.NSString
import platform.Foundation.NSTimer
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.NSMakeRange
import platform.UIKit.*

@Suppress("unused", "FunctionName")
fun MainViewController(): UIViewController {
    val probe = NSUserDefaults.standardUserDefaults.stringForKey("probe")
    if (probe != null) {
        separateBlocksAfterInput = "fix=0" !in probe
        runMarkedTextCommands()
    }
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

/**
 * Does what a Japanese keyboard does, on the view that has the keyboard: a test writes "3 mark ni" or "4 commit" to
 * /tmp/blocks-probe/ime, with a number that is new each time.
 */
@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
private fun runMarkedTextCommands() {
    var done = ""
    NSTimer.scheduledTimerWithTimeInterval(0.1, repeats = true) {
        val command = NSString.stringWithContentsOfFile("/tmp/blocks-probe/ime", NSUTF8StringEncoding, null)?.trim()
            ?: return@scheduledTimerWithTimeInterval
        if (command == done) return@scheduledTimerWithTimeInterval
        done = command
        val input = UIApplication.sharedApplication.windows.firstNotNullOfOrNull { (it as? UIView)?.findInput() }
        val words = command.split(" ")
        probeLog("IME $command on ${input?.let { it::class.simpleName }}")
        when (words.getOrNull(1)) {
            "mark" -> input?.setMarkedText(words[2], NSMakeRange(words[2].length.toULong(), 0u))
            "commit" -> input?.unmarkText()
        }
    }
}

private fun UIView.findInput(): UITextInputProtocol? {
    if (isFirstResponder() && this is UITextInputProtocol) return this
    return subviews.firstNotNullOfOrNull { (it as? UIView)?.findInput() }
}
