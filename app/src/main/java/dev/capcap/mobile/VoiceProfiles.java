package dev.capcap.mobile;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Project-local speaker profiles and cue assignments.
 *
 * Assignments are keyed by a SHA-256 fingerprint of cue timing and text, so
 * sorting cues or inserting unrelated cues does not shift speaker selections.
 * SRT remains unchanged; this metadata is stored alongside the project.
 */
final class VoiceProfiles {
    static final String DEFAULT_ID = "narrator";
    private static final int MAX_PROFILES = 100;
    private static final int MAX_ASSIGNMENTS = 10000;
    private static final int MAX_STORAGE_CHARS = 2_000_000;

    static final class Profile {
        final String id;
        final String name;
        final String voice;
        final String offlineVoice;

        Profile(String id, String name, String voice, String offlineVoice) {
            this.id = id;
            this.name = name;
            this.voice = voice;
            this.offlineVoice = offlineVoice == null ? "" : offlineVoice;
        }
    }

    private final LinkedHashMap<String, Profile> profiles = new LinkedHashMap<>();
    private final Map<String, String> assignments = new LinkedHashMap<>();

    VoiceProfiles() {
        profiles.put(DEFAULT_ID, new Profile(DEFAULT_ID, "Người dẫn chuyện", "onyx:north", ""));
    }

    synchronized void addOrUpdate(String id, String name, String voice) {
        validateId(id);
        String safeName = clean(name, 60, "Tên nhân vật");
        String safeVoice = clean(voice, 40, "Giọng đọc");
        if (!safeVoice.matches("[a-zA-Z0-9_-]+:(north|central|south|neutral)")) {
            throw new IllegalArgumentException("Cấu hình giọng đọc không hợp lệ");
        }
        if (!profiles.containsKey(id) && profiles.size() >= MAX_PROFILES) {
            throw new IllegalStateException("Tối đa " + MAX_PROFILES + " nhân vật");
        }
        profiles.put(id, new Profile(id, safeName, safeVoice, profiles.containsKey(id) ? profiles.get(id).offlineVoice : ""));
    }

    synchronized void setOfflineVoice(String profileId, String voiceName) {
        Profile current = profiles.get(profileId);
        if (current == null) throw new IllegalArgumentException("Nhân vật không tồn tại");
        String safe = voiceName == null ? "" : voiceName.trim();
        if (safe.length() > 200 || safe.indexOf('\\n') >= 0 || safe.indexOf('\\r') >= 0) {
            throw new IllegalArgumentException("ID giọng offline không hợp lệ");
        }
        profiles.put(profileId, new Profile(current.id, current.name, current.voice, safe));
    }

    synchronized String offlineVoiceFor(Srt.Cue cue) {
        Profile profile = profiles.get(profileIdFor(cue));
        return profile == null ? "" : profile.offlineVoice;
    }

    synchronized void assign(Srt.Cue cue, String profileId) {
        if (cue == null) throw new IllegalArgumentException("Câu phụ đề không hợp lệ");
        if (!profiles.containsKey(profileId)) throw new IllegalArgumentException("Nhân vật không tồn tại");
        String key = fingerprint(cue);
        if (!assignments.containsKey(key) && assignments.size() >= MAX_ASSIGNMENTS) {
            throw new IllegalStateException("Quá nhiều phân vai trong dự án");
        }
        assignments.put(key, profileId);
    }

    synchronized String profileIdFor(Srt.Cue cue) {
        if (cue == null) return DEFAULT_ID;
        String id = assignments.get(fingerprint(cue));
        return id != null && profiles.containsKey(id) ? id : DEFAULT_ID;
    }

    synchronized String voiceFor(Srt.Cue cue) {
        Profile profile = profiles.get(profileIdFor(cue));
        return profile == null ? profiles.get(DEFAULT_ID).voice : profile.voice;
    }

    synchronized String nameFor(Srt.Cue cue) {
        Profile profile = profiles.get(profileIdFor(cue));
        return profile == null ? profiles.get(DEFAULT_ID).name : profile.name;
    }

    synchronized List<Profile> all() {
        return Collections.unmodifiableList(new ArrayList<>(profiles.values()));
    }

    synchronized void remove(String profileId) {
        if (DEFAULT_ID.equals(profileId)) throw new IllegalArgumentException("Không thể xóa giọng mặc định");
        if (!profiles.containsKey(profileId)) return;
        profiles.remove(profileId);
        for (Map.Entry<String, String> entry : assignments.entrySet()) {
            if (profileId.equals(entry.getValue())) entry.setValue(DEFAULT_ID);
        }
    }

    synchronized String serialize() throws IOException {
        Properties data = new Properties();
        data.setProperty("version", "2");
        int i = 0;
        for (Profile profile : profiles.values()) {
            data.setProperty("profile." + i + ".id", profile.id);
            data.setProperty("profile." + i + ".name", profile.name);
            data.setProperty("profile." + i + ".voice", profile.voice);
            data.setProperty("profile." + i + ".offlineVoice", profile.offlineVoice);
            i++;
        }
        data.setProperty("profile.count", Integer.toString(i));
        for (Map.Entry<String, String> entry : assignments.entrySet()) {
            data.setProperty("assignment." + entry.getKey(), entry.getValue());
        }
        StringWriter writer = new StringWriter();
        data.store(writer, "CapCap voice profiles");
        String result = writer.toString();
        if (result.length() > MAX_STORAGE_CHARS) throw new IOException("Dữ liệu phân vai quá lớn");
        return result;
    }

    static VoiceProfiles deserialize(String raw) throws IOException {
        VoiceProfiles result = new VoiceProfiles();
        if (raw == null || raw.trim().isEmpty()) return result;
        if (raw.length() > MAX_STORAGE_CHARS) throw new IOException("Dữ liệu phân vai vượt giới hạn");
        Properties data = new Properties();
        try {
            data.load(new StringReader(raw));
            String version = data.getProperty("version");
            if (!"1".equals(version) && !"2".equals(version)) throw new IOException("Phiên bản dữ liệu phân vai không hỗ trợ");
            int count = Integer.parseInt(data.getProperty("profile.count", "0"));
            if (count < 1 || count > MAX_PROFILES) throw new IOException("Số lượng nhân vật không hợp lệ");
            result.profiles.clear();
            for (int i = 0; i < count; i++) {
                String id = data.getProperty("profile." + i + ".id");
                String name = data.getProperty("profile." + i + ".name");
                String voice = data.getProperty("profile." + i + ".voice");
                validateId(id);
                String safeName = clean(name, 60, "Tên nhân vật");
                String safeVoice = clean(voice, 40, "Giọng đọc");
                if (!safeVoice.matches("[a-zA-Z0-9_-]+:(north|central|south|neutral)")) {
                    throw new IOException("Cấu hình giọng đọc không hợp lệ");
                }
                String offlineVoice = "2".equals(version)
                    ? data.getProperty("profile." + i + ".offlineVoice", "") : "";
                if (offlineVoice.length() > 200 || offlineVoice.indexOf('\\n') >= 0
                        || offlineVoice.indexOf('\\r') >= 0) {
                    throw new IOException("ID giọng offline không hợp lệ");
                }
                if (result.profiles.put(id, new Profile(id, safeName, safeVoice, offlineVoice)) != null) {
                    throw new IOException("ID nhân vật bị trùng");
                }
            }
            if (!result.profiles.containsKey(DEFAULT_ID)) throw new IOException("Thiếu nhân vật mặc định");
            int assignments = 0;
            for (String key : data.stringPropertyNames()) {
                if (!key.startsWith("assignment.")) continue;
                String fingerprint = key.substring("assignment.".length());
                String profileId = data.getProperty(key);
                if (!fingerprint.matches("[a-f0-9]{64}") || !result.profiles.containsKey(profileId)) {
                    throw new IOException("Dữ liệu phân vai không hợp lệ");
                }
                if (++assignments > MAX_ASSIGNMENTS) throw new IOException("Quá nhiều phân vai");
                result.assignments.put(fingerprint, profileId);
            }
            return result;
        } catch (IllegalArgumentException e) {
            throw new IOException("Không thể đọc dữ liệu phân vai", e);
        }
    }

    private static String fingerprint(Srt.Cue cue) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String value = cue.start + "\n" + cue.end + "\n" + cue.text;
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : bytes) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 0xff));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Thiếu SHA-256", e);
        }
    }

    private static void validateId(String id) {
        if (id == null || !id.matches("[a-zA-Z0-9_-]{1,40}")) {
            throw new IllegalArgumentException("ID nhân vật không hợp lệ");
        }
    }

    private static String clean(String value, int max, String label) {
        if (value == null) throw new IllegalArgumentException(label + " không được để trống");
        String safe = value.trim();
        if (safe.isEmpty() || safe.length() > max) {
            throw new IllegalArgumentException(label + " phải có từ 1 đến " + max + " ký tự");
        }
        return safe;
    }
}
