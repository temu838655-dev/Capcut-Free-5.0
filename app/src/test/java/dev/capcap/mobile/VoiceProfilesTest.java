package dev.capcap.mobile;

import org.junit.Test;
import java.io.IOException;
import java.util.List;
import static org.junit.Assert.*;

public class VoiceProfilesTest {
    private Srt.Cue cue(long start, long end, String text) {
        return new Srt.Cue(start, end, text);
    }

    @Test public void assignsDifferentVoicesToDifferentCues() {
        VoiceProfiles profiles = new VoiceProfiles();
        profiles.addOrUpdate("hero", "Nhân vật chính", "nova:south");
        Srt.Cue first = cue(0, 1500, "Xin chào");
        Srt.Cue second = cue(1500, 3000, "Tạm biệt");
        profiles.assign(first, "hero");
        assertEquals("nova:south", profiles.voiceFor(first));
        assertEquals("Nhân vật chính", profiles.nameFor(first));
        assertEquals("onyx:north", profiles.voiceFor(second));
    }

    @Test public void assignmentsSurviveSerializationAndCueReordering() throws Exception {
        VoiceProfiles profiles = new VoiceProfiles();
        profiles.addOrUpdate("friend", "Bạn", "coral:central");
        Srt.Cue assigned = cue(2000, 3500, "Tôi đến đây");
        profiles.assign(assigned, "friend");

        VoiceProfiles restored = VoiceProfiles.deserialize(profiles.serialize());
        assertEquals("friend", restored.profileIdFor(assigned));
        assertEquals("coral:central", restored.voiceFor(assigned));
        assertEquals("onyx:north", restored.voiceFor(cue(0, 1000, "Câu khác")));
    }

    @Test public void removingSpeakerMovesAssignmentsToDefault() {
        VoiceProfiles profiles = new VoiceProfiles();
        profiles.addOrUpdate("guest", "Khách", "shimmer:neutral");
        Srt.Cue line = cue(0, 1000, "Xin chào");
        profiles.assign(line, "guest");
        profiles.remove("guest");
        assertEquals(VoiceProfiles.DEFAULT_ID, profiles.profileIdFor(line));
        assertEquals("onyx:north", profiles.voiceFor(line));
    }

    @Test public void synthesisSelectsVoiceForEachCue() throws Exception {
        VoiceProfiles profiles = new VoiceProfiles();
        profiles.addOrUpdate("villain", "Phản diện", "ash:central");
        Srt.Cue narrator = cue(0, 1000, "Mở đầu");
        Srt.Cue villain = cue(1000, 2000, "Ta sẽ trở lại");
        profiles.assign(villain, "villain");
        java.util.List<String> used = new java.util.ArrayList<>();
        AiVoice.SpeakerSpeechSource source = (text, speed, voice) -> {
            used.add(voice);
            return new byte[80];
        };
        AiVoice.synthesizeCueToFit(source, profiles, narrator, 1.0);
        AiVoice.synthesizeCueToFit(source, profiles, villain, 1.0);
        assertEquals("onyx:north", used.get(0));
        assertEquals("ash:central", used.get(1));
    }

    @Test public void offlineVoiceIsIndependentAndSurvivesSerialization() throws Exception {
        VoiceProfiles profiles = new VoiceProfiles();
        profiles.addOrUpdate("hero", "Nhân vật chính", "nova:south");
        profiles.setOfflineVoice("hero", "local-vietnamese-voice");
        Srt.Cue line = cue(0, 1200, "Xin chào");
        profiles.assign(line, "hero");
        VoiceProfiles restored = VoiceProfiles.deserialize(profiles.serialize());
        assertEquals("nova:south", restored.voiceFor(line));
        assertEquals("local-vietnamese-voice", restored.offlineVoiceFor(line));
        assertEquals("", restored.offlineVoiceFor(cue(1200, 2400, "Câu dẫn")));
    }

    @Test public void updatingAiVoiceKeepsSelectedOfflineVoice() throws Exception {
        VoiceProfiles profiles = new VoiceProfiles();
        profiles.addOrUpdate("hero", "Nhân vật chính", "nova:south");
        profiles.setOfflineVoice("hero", "installed-vietnamese-voice");
        profiles.addOrUpdate("hero", "Nhân vật chính mới", "coral:central");
        Srt.Cue line = cue(0, 1000, "Xin chào");
        profiles.assign(line, "hero");
        assertEquals("coral:central", profiles.voiceFor(line));
        assertEquals("installed-vietnamese-voice", profiles.offlineVoiceFor(line));
    }

    @Test public void missingOfflineVoiceIsPreservedInProjectMetadata() throws Exception {
        VoiceProfiles profiles = new VoiceProfiles();
        profiles.setOfflineVoice(VoiceProfiles.DEFAULT_ID, "voice-from-another-device");
        VoiceProfiles restored = VoiceProfiles.deserialize(profiles.serialize());
        assertEquals("voice-from-another-device", restored.all().get(0).offlineVoice);
    }

    @Test public void versionOneMetadataLoadsWithEmptyOfflineVoice() throws Exception {
        String old = "version=1\nprofile.count=1\nprofile.0.id=narrator\n"
                + "profile.0.name=Narrator\nprofile.0.voice=onyx:north\n";
        VoiceProfiles restored = VoiceProfiles.deserialize(old);
        Srt.Cue line = cue(0, 1000, "Hello");
        assertEquals("onyx:north", restored.voiceFor(line));
        assertEquals("", restored.offlineVoiceFor(line));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsInvalidOfflineVoiceId() {
        new VoiceProfiles().setOfflineVoice(VoiceProfiles.DEFAULT_ID, "bad\nvoice");
    }

    @Test(expected = IllegalArgumentException.class)
    public void cannotAssignUnknownSpeaker() {
        new VoiceProfiles().assign(cue(0, 1000, "Xin chào"), "missing");
    }

    @Test(expected = IllegalArgumentException.class)
    public void cannotRemoveDefaultSpeaker() {
        new VoiceProfiles().remove(VoiceProfiles.DEFAULT_ID);
    }

    @Test(expected = IOException.class)
    public void rejectsUnsupportedStoredVersion() throws Exception {
        VoiceProfiles.deserialize("version=99\n");
    }

    @Test public void exposesImmutableProfileSnapshot() {
        VoiceProfiles profiles = new VoiceProfiles();
        List<VoiceProfiles.Profile> all = profiles.all();
        assertEquals(1, all.size());
        try {
            all.clear();
            fail("Profile snapshot must be immutable");
        } catch (UnsupportedOperationException expected) {
            // Expected.
        }
    }
}
