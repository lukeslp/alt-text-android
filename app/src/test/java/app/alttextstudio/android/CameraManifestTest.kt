package app.alttextstudio.android

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertFalse
import org.junit.Test

/** External TakePicture capture must not be blocked by an ungranted app permission. */
class CameraManifestTest {
    @Test
    fun delegatedCaptureDoesNotDeclareDirectCameraPermission() {
        val manifest = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
        val permissions = manifest.getElementsByTagName("uses-permission")
        val names = (0 until permissions.length).map {
            permissions.item(it).attributes
                .getNamedItemNS("http://schemas.android.com/apk/res/android", "name").nodeValue
        }
        assertFalse(names.contains("android.permission.CAMERA"))
    }
}
