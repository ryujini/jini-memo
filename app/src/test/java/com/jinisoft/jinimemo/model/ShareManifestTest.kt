package com.jinisoft.jinimemo.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * 매니페스트와 빌드 설정이 지니 앱 공유 약속을 지키는지 확인합니다.
 *
 * - 모델을 나눠 주는 provider 가 `JINI_MODEL_SHARE`(signature) 권한으로 열려 있는지
 * - 다른 지니 앱들의 `modelshare` 창구가 패키지 가시성(`<queries>`)에 들어 있는지
 * - 버전이 gradle 한 곳에서만 정해지고, 워크플로가 그 값을 그대로 읽는지
 */
class ShareManifestTest {

    private fun file(vararg candidates: String): File? =
        candidates.map { File(it) }.firstOrNull { it.isFile }

    private val manifest: File? by lazy {
        file("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml")
    }

    private val gradle: File? by lazy {
        file("build.gradle.kts", "app/build.gradle.kts")
    }

    private val workflow: File? by lazy {
        file("../.github/workflows/build.yml", ".github/workflows/build.yml")
    }

    @Test
    fun providerIsExportedWithTheSignaturePermission() {
        val xml = manifest
        assumeTrue("매니페스트를 찾지 못했습니다", xml != null)
        val text = xml!!.readText()
        assertTrue("signature 권한을 선언해야 합니다", text.contains("com.ryujini.permission.JINI_MODEL_SHARE"))
        assertTrue("protectionLevel=signature 여야 합니다", text.contains("android:protectionLevel=\"signature\""))
        assertTrue("이 앱도 그 권한을 써야 합니다", text.contains("uses-permission") && text.contains("JINI_MODEL_SHARE"))
        assertTrue("공유 provider 가 있어야 합니다", text.contains(".model.JiniModelShareProvider"))
        assertTrue(
            "provider 는 규칙대로 만든 주소로 열려야 합니다",
            text.contains("com.jinisoft.jinimemo.modelshare")
        )
        assertTrue("지니 이름 규칙의 주소로도 열려야 합니다", text.contains("com.ryujini.jinimemo.modelshare"))
        assertTrue("provider 는 exported 여야 합니다", text.contains("android:exported=\"true\""))
        assertTrue(
            "provider 는 권한 없이 열리면 안 됩니다",
            Regex("android:name=\"\\.model\\.JiniModelShareProvider\"[^>]*android:permission=\"com\\.ryujini\\.permission\\.JINI_MODEL_SHARE\"")
                .containsMatchIn(text)
        )
        assertFalse(
            "모델 provider 에 grantUriPermissions 를 주지 않습니다",
            Regex("JiniModelShareProvider\"[^>]*grantUriPermissions").containsMatchIn(text)
        )
    }

    @Test
    fun queriesListEveryJiniAppThatSharesModels() {
        val xml = manifest
        assumeTrue("매니페스트를 찾지 못했습니다", xml != null)
        val text = xml!!.readText()
        assertTrue("<queries> 가 있어야 합니다", text.contains("<queries>"))
        for (authority in ModelShare.AUTHORITIES) {
            assertTrue("$authority 를 찾아볼 수 있어야 합니다", text.contains(authority))
        }
    }

    @Test
    fun versionIsDefinedOnceAndTheWorkflowReadsIt() {
        val build = gradle
        assumeTrue("build.gradle.kts 를 찾지 못했습니다", build != null)
        val text = build!!.readText()
        val versionCode = Regex("versionCode\\s*=\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull()
        val versionName = Regex("versionName\\s*=\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1)
        assertTrue("versionCode 가 있어야 합니다", versionCode != null && versionCode >= 8)
        assertTrue("이미 나간 1.1.5 다음 패치 버전이어야 합니다", versionName == "1.1.6")

        val wf = workflow
        assumeTrue("워크플로를 찾지 못했습니다", wf != null)
        val yml = wf!!.readText()
        assertTrue("워크플로가 gradle 의 versionName 을 읽어야 합니다", yml.contains("versionName"))
        assertFalse("워크플로에 버전을 고정하지 않습니다", Regex("APP_VERSION:\\s*\"").containsMatchIn(yml))
    }
}
