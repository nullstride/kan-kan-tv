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

    @Test public void silentModeOrZeroVolumeLeavesTheOpeningSilent() {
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
}
