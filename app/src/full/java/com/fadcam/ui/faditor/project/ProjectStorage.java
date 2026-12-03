package com.fadcam.ui.faditor.project;

import com.fadcam.Log;
import com.fadcam.FLog;
import android.content.Context;
import android.net.Uri;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.FilenameFilter;
import java.io.IOException;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Handles JSON persistence for Faditor projects.
 *
 * <p>Projects are stored in app-internal storage at:
 * {@code files/faditor/projects/{projectId}/project.json}</p>
 *
 * <p>Uses Gson for serialization with custom adapters for {@link Uri},
 * {@link Clip}, and {@link FaditorProject} types.</p>
 */
public class ProjectStorage {

    private static final String TAG = "ProjectStorage";
    private static final String PROJECTS_DIR = "faditor/projects";
    private static final String PROJECT_FILE = "project.json";

    @NonNull
    private final File projectsRoot;

    @NonNull
    private final Gson gson;
    
    @NonNull
    private final Context context;

    /**
     * Create a ProjectStorage instance.
     *
     * @param context application or activity context
     */
    public ProjectStorage(@NonNull Context context) {
        this.context = context.getApplicationContext();
        this.projectsRoot = new File(context.getFilesDir(), PROJECTS_DIR);
        if (!projectsRoot.exists()) {
            projectsRoot.mkdirs();
        }
        this.gson = createGson();
    }

    // ── Public API ───────────────────────────────────────────────────

    /**
     * Save a project to disk. Creates or overwrites the project file.
     *
     * @param project the project to save
     * @return true if successful, false otherwise
     */
    public boolean save(@NonNull FaditorProject project) {
        File projectDir = getProjectDir(project.getId());
        if (!projectDir.exists() && !projectDir.mkdirs()) {
            FLog.e(TAG, "Failed to create project directory: " + projectDir);
            return false;
        }

        // Write to a temp file and rename it into place. FileWriter truncates the real
        // file the moment it opens, so any interruption (process death, a second save
        // racing the autosave) left a 0-byte project.json — which listProjects() then
        // skips as unreadable, making the project vanish from Recent Projects.
        File file = new File(projectDir, PROJECT_FILE);
        File temp = new File(projectDir, PROJECT_FILE + ".tmp");
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(temp)) {
            java.io.Writer writer = new java.io.OutputStreamWriter(out, "UTF-8");
            gson.toJson(project, writer);
            writer.flush();
            out.getFD().sync();
            out.close();
            if (!temp.renameTo(file)) {
                // Rename can fail on some filesystems; fall back to a direct copy.
                FLog.w(TAG, "Atomic rename failed, copying directly: " + project.getId());
                // Files.copy requires API 26 but minSdk is 24, and this is exactly the
                // recovery path that must not fail on an older device. Streams work everywhere.
                copyFileStreams(temp, file);
                temp.delete();
            }
            return true;
        } catch (Exception e) {
            FLog.e(TAG, "Failed to save project: " + project.getId(), e);
            temp.delete();
            return false;
        }
    }

    /**
     * Rebuilds a project whose {@code project.json} was lost or left empty, using the
     * newest snapshot in its undo history. The snapshots are complete project JSON, so
     * an interrupted save no longer means the project is gone.
     *
     * @return the recovered project (already written back to disk), or null
     */
    @Nullable
    private FaditorProject recoverFromUndoHistory(@NonNull String projectId) {
        File file = new File(getProjectDir(projectId), UNDO_HISTORY_FILE);
        if (!file.exists()) return null;
        try (FileReader reader = new FileReader(file)) {
            JsonArray history = gson.fromJson(reader, JsonArray.class);
            if (history == null || history.size() == 0) return null;
            // Walk backwards: the newest snapshot that parses wins.
            for (int i = history.size() - 1; i >= 0; i--) {
                JsonObject entry = history.get(i).getAsJsonObject();
                if (!entry.has("snapshot")) continue;
                String snapshot = entry.get("snapshot").getAsString();
                if (snapshot == null || snapshot.isEmpty()) continue;
                FaditorProject recovered = gson.fromJson(snapshot, FaditorProject.class);
                if (recovered != null && !recovered.getTimeline().isEmpty()) {
                    save(recovered);
                    FLog.w(TAG, "Recovered project " + projectId
                            + " from undo snapshot #" + i
                            + " (" + recovered.getTimeline().getClipCount() + " clips)");
                    return recovered;
                }
            }
        } catch (Exception e) {
            FLog.w(TAG, "Undo-history recovery failed for " + projectId, e);
        }
        return null;
    }

    /**
     * Load a project from disk by ID.
     *
     * @param projectId the project ID
     * @return the loaded project, or null if not found or corrupt
     */
    @Nullable
    public FaditorProject load(@NonNull String projectId) {
        File file = new File(getProjectDir(projectId), PROJECT_FILE);
        if (!file.exists()) {
            FLog.d(TAG, "No saved project found: " + projectId);
            return null;
        }

        try (FileReader reader = new FileReader(file)) {
            FaditorProject project = gson.fromJson(reader, FaditorProject.class);
            if (project != null) return project;
        } catch (Exception e) {
            FLog.e(TAG, "Failed to load project: " + projectId, e);
        }
        return recoverFromUndoHistory(projectId);
    }

    /**
     * List all saved projects, sorted by last modified (newest first).
     *
     * @return list of project summaries (lightweight — only metadata, no full load)
     */
    @NonNull
    public List<ProjectSummary> listProjects() {
        List<ProjectSummary> result = new ArrayList<>();

        File[] dirs = projectsRoot.listFiles(File::isDirectory);
        if (dirs == null) return result;

        for (File dir : dirs) {
            File file = new File(dir, PROJECT_FILE);
            if (!file.exists()) continue;

            try (FileReader reader = new FileReader(file)) {
                JsonObject json = gson.fromJson(reader, JsonObject.class);
                if (json == null) {
                    // Empty file: a save was interrupted before the atomic write landed.
                    FLog.w(TAG, "Project file is empty, attempting recovery: " + dir.getName());
                    FaditorProject recovered = recoverFromUndoHistory(dir.getName());
                    if (recovered != null) {
                        result.add(new ProjectSummary(recovered.getId(), recovered.getName(),
                                recovered.getCreatedAt(), recovered.getLastModified(),
                                recovered.getTimeline().getClipCount() > 0
                                        ? recovered.getTimeline().getClip(0)
                                            .getSourceUri().toString() : null));
                    }
                    continue;
                }

                String id = json.has("id") ? json.get("id").getAsString() : dir.getName();
                String name = json.has("name") ? json.get("name").getAsString() : "Untitled";
                long lastModified = json.has("lastModified")
                        ? json.get("lastModified").getAsLong()
                        : file.lastModified();
                long createdAt = json.has("createdAt")
                        ? json.get("createdAt").getAsLong()
                        : lastModified;

                // Get video URI from first clip (for thumbnail in future)
                String videoUri = null;
                if (json.has("timeline")) {
                    JsonObject timeline = json.getAsJsonObject("timeline");
                    if (timeline.has("clips")) {
                        JsonArray clips = timeline.getAsJsonArray("clips");
                        if (clips.size() > 0) {
                            JsonObject firstClip = clips.get(0).getAsJsonObject();
                            if (firstClip.has("sourceUri")) {
                                videoUri = firstClip.get("sourceUri").getAsString();
                            }
                        }
                    }
                }

                result.add(new ProjectSummary(id, name, createdAt, lastModified, videoUri));
            } catch (Exception e) {
                FLog.w(TAG, "Project unreadable, attempting recovery: " + dir.getName(), e);
                FaditorProject recovered = recoverFromUndoHistory(dir.getName());
                if (recovered != null) {
                    result.add(new ProjectSummary(recovered.getId(), recovered.getName(),
                            recovered.getCreatedAt(), recovered.getLastModified(),
                            recovered.getTimeline().getClipCount() > 0
                                    ? recovered.getTimeline().getClip(0)
                                        .getSourceUri().toString() : null));
                }
            }
        }

        // Sort by lastModified descending
        Collections.sort(result, (a, b) -> Long.compare(b.lastModified, a.lastModified));
        return result;
    }

    /**
     * Delete a saved project.
     * Also cleans up any cached remuxed files for clips in this project.
     *
     * @param projectId the project ID to delete
     * @return true if deleted, false otherwise
     */
    public boolean delete(@NonNull String projectId) {
        // First, try to load the project to get clip info for cache cleanup
        FaditorProject project = null;
        try {
            project = load(projectId);
        } catch (Exception e) {
            FLog.w(TAG, "Could not load project for cache cleanup: " + projectId, e);
        }
        
        // Clean up cache files for all clips in this project
        if (project != null && project.getTimeline() != null) {
            Timeline timeline = project.getTimeline();
            
            // Clean cache for video clips
            for (int i = 0; i < timeline.getClipCount(); i++) {
                Clip clip = timeline.getClip(i);
                if (clip != null) {
                    android.net.Uri sourceUri = clip.getSourceUri();
                    if (sourceUri != null) {
                        // Extract filename from URI to use as cache prefix
                        String filename = extractFilename(sourceUri.toString());
                        if (filename != null) {
                            String baseName = filename.substring(0, Math.max(filename.lastIndexOf('.'), filename.length()));
                            com.fadcam.playback.FragmentedMp4Remuxer remuxer =
                                    new com.fadcam.playback.FragmentedMp4Remuxer(context);
                            int deleted = remuxer.deleteCacheForPrefix(baseName);
                            if (deleted > 0) {
                                FLog.d(TAG, "Cleared " + deleted + " cache files for clip: " + filename);
                            }
                        }
                    }
                }
            }
            
            // Clean cache for audio clips
            List<AudioClip> audioClips = timeline.getAudioClips();
            if (audioClips != null) {
                for (AudioClip audioClip : audioClips) {
                    if (audioClip != null && audioClip.getSourceUri() != null) {
                        String filename = extractFilename(audioClip.getSourceUri().toString());
                        if (filename != null) {
                            String baseName = filename.substring(0, Math.max(filename.lastIndexOf('.'), filename.length()));
                            com.fadcam.playback.FragmentedMp4Remuxer remuxer =
                                    new com.fadcam.playback.FragmentedMp4Remuxer(context);
                            int deleted = remuxer.deleteCacheForPrefix(baseName);
                            if (deleted > 0) {
                                FLog.d(TAG, "Cleared " + deleted + " cache files for audio: " + filename);
                            }
                        }
                    }
                }
            }
        }
        
        // Now delete the project directory
        File dir = getProjectDir(projectId);
        if (!dir.exists()) return false;

        // Delete all files in the directory
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                f.delete();
            }
        }
        boolean deleted = dir.delete();
        if (deleted) {
            FLog.i(TAG, "Project deleted: " + projectId);
        }
        return deleted;
    }
    
    /**
     * Extract filename from a URI (file path or content URI).
     *
     * @param uri the URI string
     * @return the filename, or null if extraction failed
     */
    @Nullable
    private String extractFilename(@NonNull String uri) {
        try {
            if (uri.startsWith("file://")) {
                uri = uri.substring(7);  // Remove "file://" prefix
            } else if (uri.startsWith("content://")) {
                // For content URIs, try to extract the last path segment
                int lastSlash = uri.lastIndexOf('/');
                if (lastSlash >= 0) {
                    return uri.substring(lastSlash + 1);
                }
                return null;
            }
            
            int lastSlash = uri.lastIndexOf('/');
            if (lastSlash >= 0) {
                return uri.substring(lastSlash + 1);
            }
            return uri;
        } catch (Exception e) {
            FLog.w(TAG, "Could not extract filename from URI: " + uri, e);
            return null;
        }
    }

    /**
     * Check if a project exists on disk.
     */
    public boolean exists(@NonNull String projectId) {
        return new File(getProjectDir(projectId), PROJECT_FILE).exists();
    }

    // ── Serialization helpers (for snapshot capture) ─────────────────

    /**
     * Serialize a project to a JSON string.
     * Used by UndoManager's SnapshotRestorer to capture project state.
     *
     * @param project the project to serialize
     * @return JSON string representation
     */
    @NonNull
    public String toJson(@NonNull FaditorProject project) {
        return gson.toJson(project);
    }

    /**
     * Deserialize a project from a JSON string.
     * Used by UndoManager's SnapshotRestorer to restore project state.
     *
     * @param json the JSON string to parse
     * @return the deserialized project, or null if parsing fails
     */
    @Nullable
    public FaditorProject fromJson(@NonNull String json) {
        try {
            return gson.fromJson(json, FaditorProject.class);
        } catch (Exception e) {
            FLog.e(TAG, "Failed to deserialize project from JSON snapshot", e);
            return null;
        }
    }

    // ── Undo history persistence ─────────────────────────────────────

    private static final String UNDO_HISTORY_FILE = "undo_history.json";

    /**
     * Save undo history alongside the project.
     * Each entry stores a description and a project JSON snapshot.
     *
     * @param projectId the project ID
     * @param descriptions list of action descriptions (oldest first)
     * @param snapshots    list of project JSON snapshots (oldest first)
     * @return true if saved successfully
     */
    public boolean saveUndoHistory(@NonNull String projectId,
                                   @NonNull List<String> descriptions,
                                   @NonNull List<String> snapshots) {
        File projectDir = getProjectDir(projectId);
        if (!projectDir.exists() && !projectDir.mkdirs()) {
            FLog.e(TAG, "Failed to create project directory for undo history");
            return false;
        }

        File file = new File(projectDir, UNDO_HISTORY_FILE);
        File temp = new File(projectDir, UNDO_HISTORY_FILE + ".tmp");
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(temp)) {
            java.io.Writer writer = new java.io.OutputStreamWriter(out, "UTF-8");
            JsonArray historyArray = new JsonArray();
            int count = Math.min(descriptions.size(), snapshots.size());
            for (int i = 0; i < count; i++) {
                JsonObject entry = new JsonObject();
                entry.addProperty("description", descriptions.get(i));
                entry.addProperty("snapshot", snapshots.get(i));
                historyArray.add(entry);
            }
            gson.toJson(historyArray, writer);
            writer.flush();
            out.getFD().sync();
            out.close();
            if (!temp.renameTo(file)) {
                // Files.copy requires API 26; streams keep the fallback working on 24.
                copyFileStreams(temp, file);
                temp.delete();
            }
            FLog.d(TAG, "Saved " + count + " undo history entries for: " + projectId);
            return true;
        } catch (Exception e) {
            FLog.e(TAG, "Failed to save undo history: " + projectId, e);
            temp.delete();
            return false;
        }
    }

    /**
     * Load undo history for a project.
     *
     * @param projectId the project ID
     * @param outDescriptions output list populated with descriptions (oldest first)
     * @param outSnapshots    output list populated with snapshots (oldest first)
     * @return true if loaded successfully, false if no history or error
     */
    public boolean loadUndoHistory(@NonNull String projectId,
                                   @NonNull List<String> outDescriptions,
                                   @NonNull List<String> outSnapshots) {
        File file = new File(getProjectDir(projectId), UNDO_HISTORY_FILE);
        if (!file.exists()) {
            FLog.d(TAG, "No undo history found for: " + projectId);
            return false;
        }

        try (FileReader reader = new FileReader(file)) {
            JsonArray historyArray = gson.fromJson(reader, JsonArray.class);
            if (historyArray == null) return false;

            for (int i = 0; i < historyArray.size(); i++) {
                JsonObject entry = historyArray.get(i).getAsJsonObject();
                String desc = entry.has("description")
                        ? entry.get("description").getAsString() : "Unknown";
                String snap = entry.has("snapshot")
                        ? entry.get("snapshot").getAsString() : null;
                if (snap != null) {
                    outDescriptions.add(desc);
                    outSnapshots.add(snap);
                }
            }
            FLog.d(TAG, "Loaded " + outDescriptions.size()
                    + " undo history entries for: " + projectId);
            return !outDescriptions.isEmpty();
        } catch (Exception e) {
            FLog.e(TAG, "Failed to load undo history: " + projectId, e);
            return false;
        }
    }

    // ── Internal ─────────────────────────────────────────────────────

    @NonNull
    private File getProjectDir(@NonNull String projectId) {
        return new File(projectsRoot, projectId);
    }

    @NonNull
    private Gson createGson() {
        return new GsonBuilder()
                .registerTypeAdapter(Uri.class, new UriAdapter())
                .registerTypeAdapter(FaditorProject.class, new ProjectSerializer())
                .registerTypeAdapter(FaditorProject.class, new ProjectDeserializer())
                .setPrettyPrinting()
                .create();
    }

    // ── Gson adapters ────────────────────────────────────────────────

    /**
     * Serializes/deserializes Android Uri as a plain string.
     */
    private static class UriAdapter
            implements JsonSerializer<Uri>, JsonDeserializer<Uri> {

        @Override
        public JsonElement serialize(Uri src, Type typeOfSrc,
                                     JsonSerializationContext context) {
            return context.serialize(src.toString());
        }

        @Override
        public Uri deserialize(JsonElement json, Type typeOfT,
                               JsonDeserializationContext context) throws JsonParseException {
            return Uri.parse(json.getAsString());
        }
    }

    /**
     * Custom serializer for FaditorProject (flattens nested objects).
     */
    private static class ProjectSerializer implements JsonSerializer<FaditorProject> {
        @Override
        public JsonElement serialize(FaditorProject src, Type typeOfSrc,
                                     JsonSerializationContext context) {
            JsonObject json = new JsonObject();
            json.addProperty("id", src.getId());
            json.addProperty("name", src.getName());
            json.addProperty("createdAt", src.getCreatedAt());
            json.addProperty("lastModified", src.getLastModified());

            // Serialize timeline with clips
            JsonObject timelineJson = new JsonObject();
            JsonArray clipsArray = new JsonArray();
            for (Clip clip : src.getTimeline().getClips()) {
                JsonObject clipJson = new JsonObject();
                clipJson.addProperty("id", clip.getId());
                clipJson.addProperty("sourceUri", clip.getSourceUri().toString());
                clipJson.addProperty("inPointMs", clip.getInPointMs());
                clipJson.addProperty("outPointMs", clip.getOutPointMs());
                clipJson.addProperty("sourceDurationMs", clip.getSourceDurationMs());
                clipJson.addProperty("imageClip", clip.isImageClip());
                clipJson.addProperty("speedMultiplier", clip.getSpeedMultiplier());
                clipJson.addProperty("audioMuted", clip.isAudioMuted());
                clipJson.addProperty("volumeLevel", clip.getVolumeLevel());
                clipJson.addProperty("rotationDegrees", clip.getRotationDegrees());
                clipJson.addProperty("flipHorizontal", clip.isFlipHorizontal());
                clipJson.addProperty("flipVertical", clip.isFlipVertical());
                clipJson.addProperty("cropPreset", clip.getCropPreset());
                clipJson.addProperty("cropLeft", clip.getCropLeft());
                clipJson.addProperty("cropTop", clip.getCropTop());
                clipJson.addProperty("cropRight", clip.getCropRight());
                clipJson.addProperty("cropBottom", clip.getCropBottom());
                clipsArray.add(clipJson);
            }
            timelineJson.add("clips", clipsArray);

            // Serialize audio clips
            JsonArray audioArray = new JsonArray();
            for (AudioClip ac : src.getTimeline().getAudioClips()) {
                JsonObject acJson = new JsonObject();
                acJson.addProperty("id", ac.getId());
                acJson.addProperty("sourceUri", ac.getSourceUri().toString());
                acJson.addProperty("sourceDurationMs", ac.getSourceDurationMs());
                acJson.addProperty("inPointMs", ac.getInPointMs());
                acJson.addProperty("outPointMs", ac.getOutPointMs());
                acJson.addProperty("offsetMs", ac.getOffsetMs());
                acJson.addProperty("volumeLevel", ac.getVolumeLevel());
                acJson.addProperty("muted", ac.isMuted());
                acJson.addProperty("label", ac.getLabel());
                // Serialize waveform as int array
                int[] waveform = ac.getWaveform();
                if (waveform != null) {
                    JsonArray wfArray = new JsonArray();
                    for (int val : waveform) {
                        wfArray.add(val);
                    }
                    acJson.add("waveform", wfArray);
                }
                audioArray.add(acJson);
            }
            timelineJson.add("audioClips", audioArray);
            json.add("timeline", timelineJson);

            // Serialize canvas preset
            json.addProperty("canvasPreset", src.getCanvasPreset());

            // Serialize export settings
            JsonObject exportJson = new JsonObject();
            exportJson.addProperty("resolution", src.getExportSettings().getResolution().name());
            exportJson.addProperty("quality", src.getExportSettings().getQuality().name());
            exportJson.addProperty("format", src.getExportSettings().getFormat().name());
            json.add("exportSettings", exportJson);

            return json;
        }
    }

    /**
     * Custom deserializer for FaditorProject (rebuilds from flat JSON).
     */
    private static class ProjectDeserializer implements JsonDeserializer<FaditorProject> {
        @Override
        public FaditorProject deserialize(JsonElement json, Type typeOfT,
                                          JsonDeserializationContext context)
                throws JsonParseException {
            JsonObject obj = json.getAsJsonObject();

            String name = obj.has("name") ? obj.get("name").getAsString() : "Untitled";

            // Restore project with original ID and timestamps
            FaditorProject project;
            if (obj.has("id") && obj.has("createdAt")) {
                String id = obj.get("id").getAsString();
                long createdAt = obj.get("createdAt").getAsLong();
                long lastModified = obj.has("lastModified")
                        ? obj.get("lastModified").getAsLong() : createdAt;
                project = new FaditorProject(id, name, createdAt, lastModified);
            } else {
                project = new FaditorProject(name);
            }

            // Restore timeline clips
            if (obj.has("timeline")) {
                JsonObject timelineJson = obj.getAsJsonObject("timeline");
                if (timelineJson.has("clips")) {
                    JsonArray clips = timelineJson.getAsJsonArray("clips");
                    for (int i = 0; i < clips.size(); i++) {
                        JsonObject clipObj = clips.get(i).getAsJsonObject();
                        String clipId = clipObj.get("id").getAsString();
                        Uri sourceUri = Uri.parse(clipObj.get("sourceUri").getAsString());
                        long inPointMs = clipObj.get("inPointMs").getAsLong();
                        long outPointMs = clipObj.get("outPointMs").getAsLong();
                        long sourceDurationMs = clipObj.get("sourceDurationMs").getAsLong();
                        float speed = clipObj.has("speedMultiplier")
                                ? clipObj.get("speedMultiplier").getAsFloat() : 1.0f;
                        boolean audioMuted = clipObj.has("audioMuted")
                                && clipObj.get("audioMuted").getAsBoolean();
                        float volumeLevel = clipObj.has("volumeLevel")
                                ? clipObj.get("volumeLevel").getAsFloat() : 1.0f;
                        int rotationDeg = clipObj.has("rotationDegrees")
                                ? clipObj.get("rotationDegrees").getAsInt() : 0;
                        boolean flipH = clipObj.has("flipHorizontal")
                                && clipObj.get("flipHorizontal").getAsBoolean();
                        boolean flipV = clipObj.has("flipVertical")
                                && clipObj.get("flipVertical").getAsBoolean();
                        String crop = clipObj.has("cropPreset")
                                ? clipObj.get("cropPreset").getAsString() : "none";
                        float cropL = clipObj.has("cropLeft")
                                ? clipObj.get("cropLeft").getAsFloat() : 0f;
                        float cropT = clipObj.has("cropTop")
                                ? clipObj.get("cropTop").getAsFloat() : 0f;
                        float cropR = clipObj.has("cropRight")
                                ? clipObj.get("cropRight").getAsFloat() : 1f;
                        float cropB = clipObj.has("cropBottom")
                                ? clipObj.get("cropBottom").getAsFloat() : 1f;
                        boolean imageClip = clipObj.has("imageClip")
                                && clipObj.get("imageClip").getAsBoolean();

                        Clip clip = new Clip(clipId, sourceUri,
                                inPointMs, outPointMs, sourceDurationMs,
                                speed, audioMuted, volumeLevel,
                                rotationDeg, flipH, flipV, crop,
                                cropL, cropT, cropR, cropB);
                        clip.setImageClip(imageClip);
                        project.getTimeline().addClip(clip);
                    }
                }
            }

            // Restore audio clips
            if (obj.has("timeline")) {
                JsonObject tl = obj.getAsJsonObject("timeline");
                if (tl.has("audioClips")) {
                    JsonArray audioArr = tl.getAsJsonArray("audioClips");
                    for (int i = 0; i < audioArr.size(); i++) {
                        JsonObject acObj = audioArr.get(i).getAsJsonObject();
                        Uri acUri = Uri.parse(acObj.get("sourceUri").getAsString());
                        long acDuration = acObj.get("sourceDurationMs").getAsLong();
                        AudioClip ac = new AudioClip(acUri, acDuration);
                        ac.setInPointMs(acObj.get("inPointMs").getAsLong());
                        ac.setOutPointMs(acObj.get("outPointMs").getAsLong());
                        if (acObj.has("offsetMs")) {
                            ac.setOffsetMs(acObj.get("offsetMs").getAsLong());
                        }
                        if (acObj.has("volumeLevel")) {
                            ac.setVolumeLevel(acObj.get("volumeLevel").getAsFloat());
                        }
                        if (acObj.has("muted")) {
                            ac.setMuted(acObj.get("muted").getAsBoolean());
                        }
                        if (acObj.has("label")) {
                            ac.setLabel(acObj.get("label").getAsString());
                        }
                        if (acObj.has("waveform")) {
                            JsonArray wfArr = acObj.getAsJsonArray("waveform");
                            int[] waveform = new int[wfArr.size()];
                            for (int j = 0; j < wfArr.size(); j++) {
                                waveform[j] = wfArr.get(j).getAsInt();
                            }
                            ac.setWaveform(waveform);
                        }
                        project.getTimeline().addAudioClip(ac);
                    }
                }
            }

            // Restore canvas preset
            if (obj.has("canvasPreset")) {
                project.setCanvasPreset(obj.get("canvasPreset").getAsString());
            }

            // Restore export settings
            if (obj.has("exportSettings")) {
                JsonObject expObj = obj.getAsJsonObject("exportSettings");
                ExportSettings settings = project.getExportSettings();
                if (expObj.has("resolution")) {
                    try {
                        settings.setResolution(
                                ExportSettings.Resolution.valueOf(
                                        expObj.get("resolution").getAsString()));
                    } catch (IllegalArgumentException ignored) { }
                }
                if (expObj.has("quality")) {
                    try {
                        settings.setQuality(
                                ExportSettings.Quality.valueOf(
                                        expObj.get("quality").getAsString()));
                    } catch (IllegalArgumentException ignored) { }
                }
                if (expObj.has("format")) {
                    try {
                        settings.setFormat(
                                ExportSettings.Format.valueOf(
                                        expObj.get("format").getAsString()));
                    } catch (IllegalArgumentException ignored) { }
                }
            }

            return project;
        }
    }

    // ── Project summary (lightweight) ────────────────────────────────

    /**
     * Lightweight summary of a saved project for list display.
     * Avoids loading full project data.
     */
    public static class ProjectSummary {

        @NonNull
        public final String id;

        @NonNull
        public final String name;

        public final long createdAt;

        public final long lastModified;

        /** First clip's video URI string (can be null). */
        @Nullable
        public final String videoUri;

        public ProjectSummary(@NonNull String id, @NonNull String name,
                              long createdAt, long lastModified,
                              @Nullable String videoUri) {
            this.id = id;
            this.name = name;
            this.createdAt = createdAt;
            this.lastModified = lastModified;
            this.videoUri = videoUri;
        }
    }

    /** Copies {@code from} over {@code to} using plain streams (API 24 compatible). */
    private static void copyFileStreams(java.io.File from, java.io.File to) throws java.io.IOException {
        try (java.io.InputStream in = new java.io.FileInputStream(from);
             java.io.OutputStream out = new java.io.FileOutputStream(to, false)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
        }
    }

}
