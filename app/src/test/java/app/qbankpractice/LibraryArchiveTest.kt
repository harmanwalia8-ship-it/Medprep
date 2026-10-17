package app.qbankpractice

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LibraryArchiveTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()
    private val pdf: ByteArray = ("%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n%%EOF\n")
        .toByteArray(StandardCharsets.US_ASCII)
    private val html: ByteArray =
        """<!doctype html><html><script>const QUESTIONS=[{"question":"Test?","options":["A","B"],"answer":"A"}]</script></html>"""
            .toByteArray(StandardCharsets.UTF_8)

    private fun fingerprint(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun newIds(): Pair<String, String> {
        val id = fingerprint(System.nanoTime().toString())
        return "qbank:$id" to "html:$id"
    }
    private fun addPdf(vault: PdfVault, id: String) {
        assertTrue(vault.begin(id, "Medicine.pdf", pdf.size.toLong()))
        assertTrue(vault.append(id, Base64.encodeToString(pdf, Base64.NO_WRAP)))
        assertTrue(vault.finish(id))
        assertTrue(vault.has(id, pdf.size.toLong()))
    }
    private fun addHtml(vault: HtmlVault, id: String) {
        assertTrue(vault.begin(id, "Medicine.html", html.size.toLong()))
        assertTrue(vault.append(id, Base64.encodeToString(html, Base64.NO_WRAP)))
        assertTrue(vault.finish(id))
        assertTrue(vault.has(id, html.size.toLong()))
    }

    @Test fun backupAndRestoreContainsPdfHtmlAndProgress() {
        val (id, htmlId) = newIds()
        val pdfVault = PdfVault(context)
        val htmlVault = HtmlVault(context)
        addPdf(pdfVault, id)
        addHtml(htmlVault, htmlId)
        val progress = """{"medprep":"sync","v":4,"data":"synthetic"}"""
        val archive = ByteArrayOutputStream()
        assertEquals(2, pdfVault.exportZip(archive, progress, htmlVault))
        val fileNames = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(archive.toByteArray())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                fileNames.add(entry.name)
                zip.closeEntry()
            }
        }
        assertTrue(fileNames.contains("manifest.json"))
        assertTrue(fileNames.contains("html-manifest.json"))
        assertTrue(fileNames.contains("progress.json"))
        assertEquals(5, fileNames.size)
        assertTrue(pdfVault.remove(id))
        assertTrue(htmlVault.remove(htmlId))
        assertFalse(pdfVault.has(id, pdf.size.toLong()))
        assertFalse(htmlVault.has(htmlId, html.size.toLong()))
        assertEquals(2, pdfVault.importZip(ByteArrayInputStream(archive.toByteArray()), htmlVault))
        assertTrue(pdfVault.has(id, pdf.size.toLong()))
        assertTrue(htmlVault.has(htmlId, html.size.toLong()))
        assertEquals(progress, pdfVault.takeRestoredProgress())
        assertEquals("", pdfVault.takeRestoredProgress())
        assertTrue(JSONObject(pdfVault.list()).getJSONArray("files").length() > 0)
    }

    @Test fun sameSizeDamagedLocalPdfIsNotTrustedOrKeptOnRestore() {
        val (id, _) = newIds()
        val vault = PdfVault(context)
        addPdf(vault, id)
        val archive = ByteArrayOutputStream()
        vault.exportZip(archive)
        val file = File(context.filesDir, "pdf_vault/${fingerprint(id)}.pdf")
        assertTrue(file.isFile)
        val damaged = pdf.copyOf()
        damaged[12] = (damaged[12].toInt() xor 1).toByte()
        file.writeBytes(damaged)
        assertEquals(pdf.size.toLong(), file.length())
        assertFalse(vault.has(id, pdf.size.toLong()))
        assertEquals(1, vault.importZip(ByteArrayInputStream(archive.toByteArray())))
        assertArrayEquals(pdf, file.readBytes())
        assertTrue(vault.has(id, pdf.size.toLong()))
    }

    @Test fun corruptedZipSourceIsRejectedBeforePublication() {
        val (id, _) = newIds()
        val vault = PdfVault(context)
        addPdf(vault, id)
        val clean = ByteArrayOutputStream()
        vault.exportZip(clean)
        val corrupted = ByteArrayOutputStream()
        ZipInputStream(ByteArrayInputStream(clean.toByteArray())).use { input ->
            ZipOutputStream(corrupted).use { output ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    val bytes = input.readBytes()
                    if (entry.name.endsWith(".pdf")) {
                        bytes[10] = (bytes[10].toInt() xor 4).toByte()
                    }
                    output.putNextEntry(ZipEntry(entry.name))
                    output.write(bytes)
                    output.closeEntry()
                    input.closeEntry()
                }
            }
        }
        assertTrue(vault.remove(id))
        assertThrows(IllegalStateException::class.java) {
            vault.importZip(ByteArrayInputStream(corrupted.toByteArray()))
        }
        assertFalse(vault.has(id, pdf.size.toLong()))
    }

    @Test fun damagedPdfIndexNeverTurnsAnExistingVaultIntoAnEmptyLibrary() {
        val (id, _) = newIds()
        val vault = PdfVault(context)
        addPdf(vault, id)
        val source = File(context.filesDir, "pdf_vault/${fingerprint(id)}.pdf")
        assertTrue(source.isFile)
        val index = File(context.filesDir, "pdf_vault/manifest.json")
        val previous = index.readBytes()
        try {
            index.writeText("{corrupt:", Charsets.UTF_8)
            assertThrows(IllegalStateException::class.java) { vault.list() }
            assertThrows(IllegalStateException::class.java) {
                vault.exportZip(ByteArrayOutputStream())
            }
            assertTrue("Original PDF must survive index damage", source.isFile)
            assertArrayEquals(pdf, source.readBytes())
        } finally {
            index.writeBytes(previous)
        }
        assertTrue(vault.has(id, pdf.size.toLong()))
        assertTrue(vault.remove(id))
    }

    @Test fun damagedHtmlIndexNeverSilentlyDiscardsImportedSources() {
        val (_, id) = newIds()
        val vault = HtmlVault(context)
        addHtml(vault, id)
        val source = File(context.filesDir, "html_vault/${fingerprint(id)}.html")
        val index = File(context.filesDir, "html_vault/manifest.json")
        assertTrue(source.isFile)
        val previous = index.readBytes()
        try {
            index.writeText("{broken:", Charsets.UTF_8)
            assertThrows(IllegalStateException::class.java) { vault.list() }
            assertArrayEquals(html, source.readBytes())
        } finally {
            index.writeBytes(previous)
        }
        assertTrue(vault.has(id, html.size.toLong()))
        assertTrue(vault.remove(id))
    }

    @Test fun interruptedIndexWritePreservesLastCommittedManifest() {
        val (id, _) = newIds()
        val vault = PdfVault(context)
        addPdf(vault, id)
        val index = android.util.AtomicFile(File(context.filesDir, "pdf_vault/manifest.json"))
        // Simulate power loss during the replacement write: no finishWrite().
        val stream = index.startWrite()
        stream.write("{partial".toByteArray())
        stream.close()
        assertTrue("Prior committed record must be readable after interruption",
            PdfVault(context).has(id, pdf.size.toLong()))
        assertTrue(PdfVault(context).remove(id))
    }

    @Test fun backupRefusesIncompleteSourceInsteadOfPublishingPartialArchive() {
        val (id, htmlId) = newIds()
        val pdfVault = PdfVault(context)
        val htmlVault = HtmlVault(context)
        addPdf(pdfVault, id)
        addHtml(htmlVault, htmlId)
        val source = File(context.filesDir, "pdf_vault/${fingerprint(id)}.pdf")
        val previous = source.readBytes()
        try {
            // Same length, valid PDF signature, wrong SHA-256.
            source.writeBytes(previous.clone().apply { this[11] = (this[11].toInt() xor 1).toByte() })
            assertThrows(IllegalStateException::class.java) {
                pdfVault.exportZip(ByteArrayOutputStream(), null, htmlVault)
            }
            assertTrue("Damaged original is retained for inspection", source.isFile)
        } finally { source.writeBytes(previous) }

        val htmlSource = File(context.filesDir, "html_vault/${fingerprint(htmlId)}.html")
        val oldHtml = htmlSource.readBytes()
        try {
            htmlSource.writeBytes(oldHtml.clone().apply { this[25] = (this[25].toInt() xor 1).toByte() })
            assertThrows(IllegalStateException::class.java) {
                pdfVault.exportZip(ByteArrayOutputStream(), null, htmlVault)
            }
        } finally { htmlSource.writeBytes(oldHtml) }
        assertTrue(pdfVault.has(id, pdf.size.toLong()))
        assertTrue(htmlVault.has(htmlId, html.size.toLong()))
        assertTrue(pdfVault.remove(id))
        assertTrue(htmlVault.remove(htmlId))
    }
}
