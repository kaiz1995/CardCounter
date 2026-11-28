package com.example.cardcounter.persistence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class KeyEventLogTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun writesFormattedLinesAndPersistsToEventsLog() {
        val dir = tempFolder.newFolder("logs")
        var now = 1_700_000_000_123L
        val log = KeyEventLog(
            dir = dir,
            maxFileBytes = KeyEventLog.DEFAULT_MAX_FILE_BYTES,
            clock = { now },
            mirrorToLogcat = false
        )

        log.i("CaptureProbe", "CAPTURE_STARTED requested=2400x1080")
        now += 500L
        log.w("CaptureProbe", "YOLO_DISABLED", IllegalStateException("missing model"))
        now += 250L
        log.e("CaptureProbe", "CAPTURE_FAILED", RuntimeException("boom"))
        log.flushForTest()

        val eventsFile = File(dir, KeyEventLog.CURRENT_FILE_NAME)
        assertTrue(eventsFile.exists())
        val lines = eventsFile.readLines(Charsets.UTF_8)
        assertEquals(3, lines.size)

        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        assertEquals(
            "${fmt.format(Date(1_700_000_000_123L))} I/CaptureProbe CAPTURE_STARTED requested=2400x1080",
            lines[0]
        )
        assertEquals(
            "${fmt.format(Date(1_700_000_000_623L))} W/CaptureProbe YOLO_DISABLED IllegalStateException: missing model",
            lines[1]
        )
        assertEquals(
            "${fmt.format(Date(1_700_000_000_873L))} E/CaptureProbe CAPTURE_FAILED RuntimeException: boom",
            lines[2]
        )
        assertFalse(File(dir, KeyEventLog.PREV_FILE_NAME).exists())
    }

    @Test
    fun rotatesToPrevLogWhenExceedingMaxFileBytes() {
        val dir = tempFolder.newFolder("rotate_once")
        val maxBytes = 140L
        val log = KeyEventLog(
            dir = dir,
            maxFileBytes = maxBytes,
            clock = { 1_700_000_000_000L },
            mirrorToLogcat = false
        )

        repeat(4) { index ->
            log.i("CaptureProbe", "EVENT_$index payload=0123456789")
        }
        log.flushForTest()

        val currentFile = File(dir, KeyEventLog.CURRENT_FILE_NAME)
        val prevFile = File(dir, KeyEventLog.PREV_FILE_NAME)
        assertTrue(currentFile.exists())
        assertTrue(prevFile.exists())
        assertTrue(currentFile.length() <= maxBytes)
        assertTrue(prevFile.length() <= maxBytes)
        assertTrue(currentFile.length() + prevFile.length() <= maxBytes * 2)

        val prevLines = prevFile.readLines(Charsets.UTF_8)
        val currentLines = currentFile.readLines(Charsets.UTF_8)
        assertTrue(prevLines.first().contains("EVENT_0"))
        assertTrue(currentLines.last().contains("EVENT_3"))
        assertEquals(4, prevLines.size + currentLines.size)
    }

    @Test
    fun repeatedRotationsOverwritePrevLogAndKeepAtMostTwoFiles() {
        val dir = tempFolder.newFolder("rotate_many")
        val maxBytes = 130L
        val log = KeyEventLog(
            dir = dir,
            maxFileBytes = maxBytes,
            clock = { 1_700_000_000_000L },
            mirrorToLogcat = false
        )

        repeat(10) { index ->
            log.i("CaptureProbe", "SEQ_$index payload=abcdefghij")
        }
        log.flushForTest()

        val files = dir.listFiles()?.map { it.name }?.toSet().orEmpty()
        assertEquals(setOf(KeyEventLog.CURRENT_FILE_NAME, KeyEventLog.PREV_FILE_NAME), files)

        val currentFile = File(dir, KeyEventLog.CURRENT_FILE_NAME)
        val prevFile = File(dir, KeyEventLog.PREV_FILE_NAME)
        assertTrue(currentFile.length() <= maxBytes)
        assertTrue(prevFile.length() <= maxBytes)

        val allRemaining = prevFile.readText(Charsets.UTF_8) + currentFile.readText(Charsets.UTF_8)
        assertFalse(allRemaining.contains("SEQ_0 "))
        assertTrue(allRemaining.contains("SEQ_9 "))
    }
}
