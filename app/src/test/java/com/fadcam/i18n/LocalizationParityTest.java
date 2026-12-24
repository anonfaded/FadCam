package com.fadcam.i18n;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Guards translation completeness whenever English strings change.
 *
 * <p>Android silently falls back to English when a locale is missing a key, and unused
 * stale translations accumulate unnoticed. These checks fail the unit tests instead:
 * every locale must cover the current English source exactly, keep placeholders intact,
 * and keep the Lite Pro overrides complete.
 */
public class LocalizationParityTest {

    private static final Pattern PLACEHOLDER = Pattern.compile(
            "%(?:\\d+\\$)?[-#+,(]*\\d*\\.?\\d*(?:[sSdDxXoOfFeEgGaAbBhHcCtTtTn%])");

    /** Module root, injected by Gradle because JVM tests do not run from the repo root. */
    private static final String MODULE_DIR = System.getProperty("fadcamModuleDir", "app");

    private static final File MAIN_RES = resolve("app/src/main/res");
    private static final File LITE_RES = resolve("app/src/liteCommon/res");

    @Test
    public void mainLocalesCoverEnglishStringsExactly() throws Exception {
        ResourceFile english = load(new File(MAIN_RES, "values/strings.xml"));
        List<String> problems = new ArrayList<>();

        for (String localeDir : localeDirs(MAIN_RES)) {
            ResourceFile locale = load(new File(MAIN_RES + "/" + localeDir + "/strings.xml"));
            addDuplicateProblems(localeDir, locale, problems);

            for (Map.Entry<String, Element> entry : english.strings.entrySet()) {
                String name = entry.getKey();
                Element en = entry.getValue();
                Element loc = locale.strings.get(name);
                if (isTranslatableFalse(en)) {
                    continue;
                }
                if (loc == null) {
                    problems.add(localeDir + ": missing string " + name);
                    continue;
                }
                if (isTranslatableFalse(loc)) {
                    problems.add(localeDir + ": string " + name + " is marked translatable=false");
                }
                if (isFormattedFalse(en) != isFormattedFalse(loc)) {
                    problems.add(localeDir + ": string " + name + " has mismatched formatted attribute");
                }
            }
            for (String name : locale.strings.keySet()) {
                if (!english.strings.containsKey(name)) {
                    problems.add(localeDir + ": stale string " + name);
                }
            }
        }

        assertTrue("String parity failures:\n" + join(problems), problems.isEmpty());
    }

    @Test
    public void mainLocalePlaceholdersMatchEnglish() throws Exception {
        ResourceFile english = load(new File(MAIN_RES, "values/strings.xml"));
        List<String> problems = new ArrayList<>();

        for (String localeDir : localeDirs(MAIN_RES)) {
            ResourceFile locale = load(new File(MAIN_RES + "/" + localeDir + "/strings.xml"));
            for (Map.Entry<String, Element> entry : english.strings.entrySet()) {
                String name = entry.getKey();
                Element en = entry.getValue();
                Element loc = locale.strings.get(name);
                if (loc == null || isTranslatableFalse(en) || isFormattedFalse(en) || isFormattedFalse(loc)) {
                    continue;
                }
                Map<String, Integer> expected = placeholders(en.getTextContent());
                Map<String, Integer> actual = placeholders(loc.getTextContent());
                if (!expected.equals(actual)) {
                    problems.add(localeDir + ": placeholder mismatch in " + name
                            + " expected " + expected + " got " + actual);
                }
            }
        }

        assertTrue("Placeholder parity failures:\n" + join(problems), problems.isEmpty());
    }

    @Test
    public void mainLocalesCoverPluralsAndArrays() throws Exception {
        ResourceFile english = load(new File(MAIN_RES, "values/strings.xml"));
        List<String> problems = new ArrayList<>();

        for (String localeDir : localeDirs(MAIN_RES)) {
            ResourceFile locale = load(new File(MAIN_RES + "/" + localeDir + "/strings.xml"));

            for (Map.Entry<String, Element> entry : english.plurals.entrySet()) {
                String name = entry.getKey();
                if (isTranslatableFalse(entry.getValue())) {
                    continue;
                }
                if (!locale.plurals.containsKey(name)) {
                    problems.add(localeDir + ": missing plural " + name);
                }
            }
            for (String name : locale.plurals.keySet()) {
                if (!english.plurals.containsKey(name)) {
                    problems.add(localeDir + ": stale plural " + name);
                }
            }

            checkArrays(localeDir, "string-array", english.stringArrays, locale.stringArrays,
                    problems);
            checkArrays(localeDir, "integer-array", english.integerArrays,
                    locale.integerArrays, problems);
        }

        assertTrue("Plural/array parity failures:\n" + join(problems), problems.isEmpty());
    }

    @Test
    public void liteCommonLocalesCoverBaseStringsExactly() throws Exception {
        ResourceFile base = load(new File(LITE_RES, "values/strings.xml"));
        List<String> problems = new ArrayList<>();

        for (String localeDir : localeDirs(LITE_RES)) {
            ResourceFile locale = load(new File(LITE_RES + "/" + localeDir + "/strings.xml"));
            addDuplicateProblems(localeDir, locale, problems);

            for (Map.Entry<String, Element> entry : base.strings.entrySet()) {
                String name = entry.getKey();
                Element en = entry.getValue();
                Element loc = locale.strings.get(name);
                if (loc == null) {
                    problems.add(localeDir + ": missing string " + name);
                    continue;
                }
                if (isTranslatableFalse(en) && !isTranslatableFalse(loc)) {
                    problems.add(localeDir + ": string " + name + " should stay translatable=false");
                }
                if (!isTranslatableFalse(en) && isTranslatableFalse(loc)) {
                    problems.add(localeDir + ": string " + name + " is marked translatable=false");
                }
                if (isFormattedFalse(en) != isFormattedFalse(loc)) {
                    problems.add(localeDir + ": string " + name + " has mismatched formatted attribute");
                }
                if (!isFormattedFalse(en) && !isFormattedFalse(loc)) {
                    Map<String, Integer> expected = placeholders(en.getTextContent());
                    Map<String, Integer> actual = placeholders(loc.getTextContent());
                    if (!expected.equals(actual)) {
                        problems.add(localeDir + ": placeholder mismatch in " + name
                                + " expected " + expected + " got " + actual);
                    }
                }
            }
            for (String name : locale.strings.keySet()) {
                if (!base.strings.containsKey(name)) {
                    problems.add(localeDir + ": stale string " + name);
                }
            }
        }

        assertTrue("Lite Common parity failures:\n" + join(problems), problems.isEmpty());
    }

    private static void checkArrays(String localeDir, String tag,
                                    Map<String, Element> englishArrays,
                                    Map<String, Element> localeArrays,
                                    List<String> problems) {
        for (Map.Entry<String, Element> entry : englishArrays.entrySet()) {
            String name = entry.getKey();
            Element en = entry.getValue();
            if (isTranslatableFalse(en)) {
                continue;
            }
            Element loc = localeArrays.get(name);
            if (loc == null) {
                problems.add(localeDir + ": missing " + tag + " " + name);
                continue;
            }
            int expectedCount = arrayItemCount(en);
            int actualCount = arrayItemCount(loc);
            if (expectedCount != actualCount) {
                problems.add(localeDir + ": " + tag + " " + name
                        + " has " + actualCount + " items, expected " + expectedCount);
            }
        }
        for (String name : localeArrays.keySet()) {
            if (!englishArrays.containsKey(name)) {
                problems.add(localeDir + ": stale " + tag + " " + name);
            }
        }
    }

    private static void addDuplicateProblems(String localeDir, ResourceFile locale,
                                             List<String> problems) {
        for (String id : locale.duplicateIds) {
            problems.add(localeDir + ": duplicate resource " + id);
        }
    }

    private static Map<String, Integer> placeholders(String value) {
        Map<String, Integer> counts = new TreeMap<>();
        Matcher matcher = PLACEHOLDER.matcher(value);
        while (matcher.find()) {
            counts.merge(matcher.group(), 1, Integer::sum);
        }
        return counts;
    }

    private static int arrayItemCount(Element array) {
        int count = 0;
        NodeList children = array.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            if (children.item(i) instanceof Element
                    && "item".equals(((Element) children.item(i)).getTagName())) {
                count++;
            }
        }
        return count;
    }

    private static boolean isTranslatableFalse(Element element) {
        return "false".equals(element.getAttribute("translatable"));
    }

    private static boolean isFormattedFalse(Element element) {
        return "false".equals(element.getAttribute("formatted"));
    }

    private static List<String> localeDirs(File resDir) {
        assertTrue("Missing resource dir: " + resDir, resDir.isDirectory());
        File[] dirs = resDir.listFiles(File::isDirectory);
        assertTrue("No locale dirs under " + resDir, dirs != null);
        Set<String> names = new TreeSet<>();
        for (File dir : dirs) {
            if (dir.getName().startsWith("values-")
                    && new File(dir, "strings.xml").isFile()) {
                names.add(dir.getName());
            }
        }
        assertFalse("No locale dirs under " + resDir, names.isEmpty());
        return new ArrayList<>(names);
    }

    private static ResourceFile load(File file) throws Exception {
        assertTrue("Missing resource file: " + file, file.isFile());
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        Document document = factory.newDocumentBuilder().parse(file);
        Element root = document.getDocumentElement();

        ResourceFile result = new ResourceFile();
        Set<String> seen = new HashSet<>();
        NodeList children = root.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node node = children.item(i);
            if (!(node instanceof Element)) {
                continue;
            }
            Element element = (Element) node;
            String tag = element.getTagName();
            if (!isResourceTag(tag)) {
                continue;
            }
            String name = element.getAttribute("name");
            String id = tag + ":" + name;
            if (!seen.add(id)) {
                result.duplicateIds.add(id);
            }
            switch (tag) {
                case "string":
                    result.strings.put(name, element);
                    break;
                case "plurals":
                    result.plurals.put(name, element);
                    break;
                case "string-array":
                    result.stringArrays.put(name, element);
                    break;
                case "integer-array":
                    result.integerArrays.put(name, element);
                    break;
                default:
                    break;
            }
        }
        return result;
    }

    private static boolean isResourceTag(String tag) {
        return "string".equals(tag) || "plurals".equals(tag)
                || "string-array".equals(tag) || "integer-array".equals(tag);
    }

    private static String join(List<String> problems) {
        if (problems.isEmpty()) {
            return "";
        }
        List<String> sorted = new ArrayList<>(problems);
        Collections.sort(sorted);
        return "\n  " + String.join("\n  ", sorted);
    }

    private static File resolve(String relative) {
        // Paths are written repo-relative ("app/src/..."): strip the leading module dir
        // when it is already part of MODULE_DIR (same convention as other JVM tests).
        String path = relative.startsWith("app/") ? relative.substring(4) : relative;
        return new File(MODULE_DIR, path);
    }

    private static final class ResourceFile {
        final Map<String, Element> strings = new HashMap<>();
        final Map<String, Element> plurals = new HashMap<>();
        final Map<String, Element> stringArrays = new HashMap<>();
        final Map<String, Element> integerArrays = new HashMap<>();
        final List<String> duplicateIds = new ArrayList<>();
    }
}
