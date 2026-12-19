package com.kankan.iptv.ui;

import org.junit.Test;
import static org.junit.Assert.*;

public class StartupSoundTest {
    private static final class Player implements StartupSound.Player {
        Runnable ready;
        int plays, stops, releases;
        @Override public void load(Runnable ready) { this.ready = ready; }
        @Override public int play() { plays++; return 7; }
        @Override public void stop(int stream) { assertEquals(7, stream); stops++; }
        @Override public void release() { releases++; }
    }

    @Test public void theReadyCueStartsOnceAndStopsWhenTheOpeningFinishes() {
        Player player = new Player();
        StartupSound sound = new StartupSound(player, () -> true);
        player.ready.run();
        sound.start();
        sound.start();
        assertEquals(1, player.plays);
        sound.release();
        sound.release();
        assertEquals(1, player.stops);
        assertEquals(1, player.releases);
    }

    @Test public void anUnreadyCueNeverDelaysTheOpeningOrStartsLate() {
        Player player = new Player();
        StartupSound sound = new StartupSound(player, () -> true);
        sound.start();
        player.ready.run();
        sound.start();
        assertEquals(0, player.plays);
        sound.release();
        assertEquals(0, player.stops);
        assertEquals(1, player.releases);
    }

    @Test public void mutedMediaLeavesTheOpeningSilent() {
        Player player = new Player();
        StartupSound sound = new StartupSound(player, () -> false);
        player.ready.run();
        sound.start();
        assertEquals(0, player.plays);
        sound.release();
        assertEquals(1, player.releases);
    }

    @Test public void skippingBeforeTheCueLoadsCannotStartAudioAfterRelease() {
        Player player = new Player();
        StartupSound sound = new StartupSound(player, () -> true);
        sound.release();
        player.ready.run();
        sound.start();
        assertEquals(0, player.plays);
        assertEquals(1, player.releases);
    }

    @Test public void validPcm16WavHeaderParsesSamplesAndRejectsInvalidHeaders() {
        byte[] wav = new byte[44 + 4];
        System.arraycopy("RIFF".getBytes(), 0, wav, 0, 4);
        wav[4] = 40;
        System.arraycopy("WAVEfmt ".getBytes(), 0, wav, 8, 8);
        wav[16] = 16; // fmt chunk size
        wav[20] = 1;  // PCM
        wav[22] = 1;  // mono
        // 48000 = 0x0000BB80
        wav[24] = (byte) 0x80; wav[25] = (byte) 0xBB;
        wav[34] = 16; // 16-bit
        System.arraycopy("data".getBytes(), 0, wav, 36, 4);
        wav[40] = 4;
        wav[44] = 0x12; wav[45] = 0x34; wav[46] = 0x56; wav[47] = 0x78;

        StartupSound.WavData parsed = StartupSound.parsePcm16Wav(wav);
        assertNotNull(parsed);
        assertEquals(48000, parsed.sampleRate);
        assertEquals(1, parsed.channels);
        assertEquals(4, parsed.pcm.length);
        assertEquals(0x12, parsed.pcm[0]);
        assertNull(StartupSound.parsePcm16Wav("OggS-not-a-wav".getBytes()));
    }
}
