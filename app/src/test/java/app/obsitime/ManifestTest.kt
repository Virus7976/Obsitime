package app.obsitime

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lines the manifest must keep. Each one broke something real when it went missing. */
class ManifestTest {
    private val manifest = File("src/main/AndroidManifest.xml").readText()

    /** Without it, Android's "Install?" prompt for an update never reaches the app, and Updates says "Installing" forever. */
    @Test fun updateInstallReceiverIsDeclared() {
        assertTrue(Regex("""<receiver\s+android:name="app\.obsi\.core\.update\.InstallReceiver"""").containsMatchIn(manifest))
    }
}
