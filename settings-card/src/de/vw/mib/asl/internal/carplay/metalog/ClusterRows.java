package de.vw.mib.asl.internal.carplay.metalog;

import de.vw.mib.asl.internal.media.clients.player.TrackInfo;
import de.vw.mib.bap.mqbab2.generated.audiosd.serializer.CurrentStationInfo_Status;

/**
 * Called at the end of the patched CurrentStationInfo.setStationInfoForMirrorLink: title and artist in place of "Apple
 * CarPlay". The album line stays empty: for a single it only repeats the title (the interface has no play position for the
 * cluster that could stand there). Any failure, an empty title or another connection leaves the stock text.
 */
public final class ClusterRows {
    private static final int NONE = 0, CARPLAY = 2;
    private static final int TITLE = 72, ARTIST = 73;

    private ClusterRows() {
    }

    public static void apply(CurrentStationInfo_Status s, int connection) {
        try {
            if (connection != CARPLAY && connection != NONE) {
                return;
            }
            if (CarPlayMetaLog.isWirelessValid()) {
                set(s, CarPlayMetaLog.getWirelessTitleRow(), CarPlayMetaLog.getWirelessArtistRow());
            } else if (connection == CARPLAY && CarPlayNowPlaying.isValid()) {
                // cable: the rows as CarPlayMetaLog last put them into TrackInfo (cut to the line while scrolling)
                set(s, TrackInfo.mMetaInfos[0].avdc_audio_current_track_info__title,
                        TrackInfo.mMetaInfos[0].avdc_audio_current_track_info__artist);
            }
        } catch (Throwable t) {
            // stock text stays
        }
    }

    private static void set(CurrentStationInfo_Status s, String title, String artist) {
        if (title == null || title.length() == 0) {
            return;
        }
        String a = artist == null ? "" : artist;
        s.primaryInformation.setContent(title);
        s.pi_Type = TITLE;
        s.pi_Id = 0;
        s.secondaryInformation.setContent(a);
        s.si_Type = a.length() != 0 ? ARTIST : 0;
        s.tertiaryInformation.setContent("");
        s.ti_Type = 0;
    }
}
