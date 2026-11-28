package com.fadcam;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.assets.AssetModels;
import com.fadcam.assets.AssetRegistry;
import com.fadcam.assets.AssetState;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Proves the models, which ship as a <b>single zip</b>, unpack into the two graphs the
 * detector expects and that the registry reports them as ready.
 *
 * <p>This exists because the packaging changed from two raw files to one archive. The risk
 * in that change is not the unzip itself, it is the name lookup: {@link AssetModels}
 * resolves each graph by role suffix against the archive's member list, so a rename or a
 * missing member would leave the detector unable to find a graph while the UI still said
 * "Installed". This test fails loudly in that case instead of leaving it to a manual run.
 *
 * <p>Assumes the models have already been installed on the device — run it after the
 * download manager shows RF-DETR Nano as Installed.
 */
@RunWith(AndroidJUnit4.class)
public class ModelsArchiveInstallTest {

    private static final String TAG = "MODELSTEST";

    @Test
    public void zippedModelsResolveToBothGraphs() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AssetRegistry registry = AssetRegistry.get(context);

        AssetState state = registry.state(com.fadcam.assets.Asset.MODELS);
        assertEquals("models must be installed before this test means anything: " + state,
                AssetState.READY, state);

        File graphA = AssetModels.graphFile(context, AssetModels.GRAPH_A);
        File graphB = AssetModels.graphFile(context, AssetModels.GRAPH_B);

        assertNotNull("graph A did not resolve from the archive members", graphA);
        assertNotNull("graph B did not resolve from the archive members", graphB);
        assertTrue("graph A missing on disk: " + graphA, graphA.isFile());
        assertTrue("graph B missing on disk: " + graphB, graphB.isFile());

        // The published graph A is ~46 MB and graph B ~7 MB. Checking they are not the same
        // file and are roughly the expected sizes catches a member-name mixup, where both
        // roles resolve to one file.
        assertTrue("both roles resolved to the same file", !graphA.equals(graphB));
        assertTrue("graph A looks too small to be the backbone: " + graphA.length(),
                graphA.length() > 10L * 1024 * 1024);
        assertTrue("graph B looks too large to be the detection head: " + graphB.length(),
                graphB.length() < 20L * 1024 * 1024);
    }

    /** The archive must declare both graphs, or install would silently write one. */
    @Test
    public void manifestDeclaresBothGraphsInOneArchive() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AssetRegistry registry = AssetRegistry.get(context);
        java.util.List<com.fadcam.assets.AssetManifest.Entry> entries =
                registry.entriesFor(com.fadcam.assets.Asset.MODELS);

        assertNotNull("no manifest entries resolved for the models", entries);
        assertEquals("models are one archive now, not one entry per graph: " + entries.size(),
                1, entries.size());

        com.fadcam.assets.AssetManifest.Entry only = entries.get(0);
        assertTrue("the models entry must be an archive", only.isArchive());
        assertNotNull("archive has no member list", only.members);
        assertEquals("the archive must contain both graphs", 2, only.members.size());
    }
}
