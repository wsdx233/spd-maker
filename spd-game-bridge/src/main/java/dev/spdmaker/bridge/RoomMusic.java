package dev.spdmaker.bridge;

import com.shatteredpixel.shatteredpixeldungeon.Assets;
import com.shatteredpixel.shatteredpixeldungeon.levels.*;
import com.watabou.noosa.audio.Music;

/** Allowlisted soundtracks selected by the mounted vanilla level, not asset paths from the network. */
public enum RoomMusic {
    SILENT(null),
    SEWERS(SewerLevel.SEWER_TRACK_LIST, SewerLevel.SEWER_TRACK_CHANCES),
    PRISON(PrisonLevel.PRISON_TRACK_LIST, PrisonLevel.PRISON_TRACK_CHANCES),
    CAVES(CavesLevel.CAVES_TRACK_LIST, CavesLevel.CAVES_TRACK_CHANCES),
    CITY(CityLevel.CITY_TRACK_LIST, CityLevel.CITY_TRACK_CHANCES),
    HALLS(HallsLevel.HALLS_TRACK_LIST, HallsLevel.HALLS_TRACK_CHANCES),
    SEWERS_TENSE(Assets.Music.SEWERS_TENSE), SEWERS_BOSS(Assets.Music.SEWERS_BOSS),
    PRISON_TENSE(Assets.Music.PRISON_TENSE), PRISON_BOSS(Assets.Music.PRISON_BOSS),
    CAVES_TENSE(Assets.Music.CAVES_TENSE), CAVES_BOSS(Assets.Music.CAVES_BOSS),
    CAVES_BOSS_FINALE(Assets.Music.CAVES_BOSS_FINALE),
    CITY_TENSE(Assets.Music.CITY_TENSE), CITY_BOSS(Assets.Music.CITY_BOSS),
    CITY_BOSS_FINALE(Assets.Music.CITY_BOSS_FINALE),
    HALLS_TENSE(Assets.Music.HALLS_TENSE), HALLS_BOSS(Assets.Music.HALLS_BOSS),
    HALLS_BOSS_FINALE(Assets.Music.HALLS_BOSS_FINALE), FINALE(Assets.Music.THEME_FINALE);

    private static final RoomMusic[] PRESETS = values();
    private static final ThreadLocal<RoomMusic> CAPTURE = new ThreadLocal<>();
    private final String track;
    private final String[] playlist;
    private final float[] chances;

    RoomMusic(String track) { this(track, null, null); }
    RoomMusic(String[] playlist, float[] chances) { this(null, playlist, chances); }
    RoomMusic(String track, String[] playlist, float[] chances) {
        this.track = track;
        this.playlist = playlist;
        this.chances = chances;
    }

    public static RoomMusic capture(Level level) {
        if (!Authority.active() || CAPTURE.get() != null) throw new IllegalStateException("Expected unscoped room authority");
        CAPTURE.set(SILENT);
        try {
            level.playLevelMusic();
            return CAPTURE.get();
        } finally {
            CAPTURE.remove();
        }
    }

    public static void recordTrack(String track) {
        if (CAPTURE.get() == null) return;
        for (RoomMusic preset : PRESETS) {
            if (preset.track != null && preset.track.equals(track)) {
                CAPTURE.set(preset);
                return;
            }
        }
        CAPTURE.set(SILENT);
    }

    public static void recordPlaylist(String[] tracks) {
        if (CAPTURE.get() == null) return;
        for (RoomMusic preset : PRESETS) {
            if (tracks != null && preset.playlist == tracks) {
                CAPTURE.set(preset);
                return;
            }
        }
        CAPTURE.set(SILENT);
    }

    public void play() {
        if (playlist != null) Music.INSTANCE.playTracks(playlist, chances, false);
        else if (track != null) Music.INSTANCE.play(track, true);
        else Music.INSTANCE.end();
    }
}
