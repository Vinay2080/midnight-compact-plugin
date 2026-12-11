package dev.verloren.midnight.highlighter;

import com.intellij.openapi.editor.DefaultLanguageHighlighterColors;
import com.intellij.openapi.editor.colors.EditorColorsManager;
import com.intellij.openapi.editor.colors.EditorColorsScheme;
import com.intellij.openapi.editor.colors.TextAttributesKey;
import com.intellij.openapi.editor.colors.impl.EditorColorsSchemeImpl;
import com.intellij.openapi.editor.markup.EffectType;
import com.intellij.openapi.editor.markup.TextAttributes;
import com.intellij.openapi.options.colors.AttributesDescriptor;
import com.intellij.openapi.util.JDOMUtil;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import org.jdom.JDOMException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.awt.Color;
import java.awt.Font;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.Assert.assertNotEquals;

/**
 * Automated verification suite for Compact's bundled Light ({@code Default}, {@code Light},
 * {@code IntelliJ Light}) and Dark ({@code Darcula}, {@code Dark}, {@code Islands Dark},
 * {@code Darcula Contrast}, {@code High contrast}) color scheme defaults, key parity,
 * semantic visual distinction, fallback inheritance behavior, WCAG contrast, and user overrides.
 */
public class CompactDefaultColorSchemesTest extends BasePlatformTestCase {

    private static final String LIGHT_SCHEME_RESOURCE = "colorSchemes/CompactDefault.xml";
    private static final String DARK_SCHEME_RESOURCE = "colorSchemes/CompactDarcula.xml";
    private static final List<String> LIGHT_SCHEME_NAMES = List.of("Default", "Light", "IntelliJ Light");
    private static final List<String> DARK_SCHEME_NAMES =
            List.of("Darcula", "Dark", "Islands Dark", "Darcula Contrast", "High contrast");
    private static final Color LIGHT_BG = Color.decode("#FFFFFF");
    private static final Color ISLANDS_DARK_BG = Color.decode("#191A1C");
    private static final Color DARK_BG = Color.decode("#1E1F22");
    private static final Color DARCULA_BG = Color.decode("#2B2B2B");
    private static final Color HIGH_CONTRAST_BG = Color.decode("#000000");
    private static final double MIN_WCAG_AA_CONTRAST = 4.5;

    private record SchemeEntry(String foreground, Integer fontType, Integer effectType, String effectColor) {
    }

    public void testLightAndDarkSchemeResourcesLoadAndMatchDefinedKeys() throws Exception {
        Set<String> validKeys = Arrays.stream(CompactHighlighterColors.DESCRIPTORS)
                .map(AttributesDescriptor::getKey)
                .map(TextAttributesKey::getExternalName)
                .collect(Collectors.toUnmodifiableSet());

        Map<String, SchemeEntry> lightEntries = parseSchemeResource(LIGHT_SCHEME_RESOURCE);
        Map<String, SchemeEntry> darkEntries = parseSchemeResource(DARK_SCHEME_RESOURCE);

        assertFalse("Light color scheme resource must define attributes", lightEntries.isEmpty());
        assertFalse("Dark color scheme resource must define attributes", darkEntries.isEmpty());
        assertEquals("Light and Dark scheme resources must define the same attribute keys",
                lightEntries.keySet(), darkEntries.keySet());

        for (String key : lightEntries.keySet()) {
            assertTrue("Unknown Compact TextAttributesKey in scheme XML: " + key, validKeys.contains(key));
        }
    }

    public void testPluginXmlRegistersAllBundledLightAndDarkSchemes() throws Exception {
        Map<String, Set<String>> registeredFilesByScheme = parsePluginXmlAdditionalTextAttributes();

        for (String lightScheme : LIGHT_SCHEME_NAMES) {
            Set<String> files = registeredFilesByScheme.get(lightScheme);
            assertNotNull("plugin.xml must register CompactDefault.xml for scheme: " + lightScheme, files);
            assertTrue("plugin.xml must map " + lightScheme + " to " + LIGHT_SCHEME_RESOURCE,
                    files.contains(LIGHT_SCHEME_RESOURCE));
        }
        for (String darkScheme : DARK_SCHEME_NAMES) {
            Set<String> files = registeredFilesByScheme.get(darkScheme);
            assertNotNull("plugin.xml must register CompactDarcula.xml for scheme: " + darkScheme, files);
            assertTrue("plugin.xml must map " + darkScheme + " to " + DARK_SCHEME_RESOURCE,
                    files.contains(DARK_SCHEME_RESOURCE));
        }
    }

    public void testEditorColorsManagerAppliesDistinctColorsForBundledLightAndDarkSchemes() {
        EditorColorsManager colorsManager = EditorColorsManager.getInstance();
        EditorColorsScheme defaultScheme = colorsManager.getScheme("Default");
        EditorColorsScheme darculaScheme = colorsManager.getScheme("Darcula");

        assertNotNull("Default light scheme must be available", defaultScheme);
        assertNotNull("Darcula dark scheme must be available", darculaScheme);

        assertDistinctSemanticAttributes(defaultScheme, "Default");
        assertDistinctSemanticAttributes(darculaScheme, "Darcula");

        for (String schemeName : LIGHT_SCHEME_NAMES) {
            EditorColorsScheme scheme = colorsManager.getScheme(schemeName);
            if (scheme != null) {
                assertDistinctSemanticAttributes(scheme, schemeName);
            }
        }
        for (String schemeName : DARK_SCHEME_NAMES) {
            EditorColorsScheme scheme = colorsManager.getScheme(schemeName);
            if (scheme != null) {
                assertDistinctSemanticAttributes(scheme, schemeName);
            }
        }
    }

    public void testChildSchemeFallbackInterceptionRequiresDirectBundledAttributes()
            throws IOException, JDOMException {
        EditorColorsSchemeImpl bareParent = new EditorColorsSchemeImpl(null);
        bareParent.setName("BareDefault");
        EditorColorsSchemeImpl lightChild = new EditorColorsSchemeImpl(bareParent);
        lightChild.setName("Light");
        Color keywordBlue = Color.decode("#0033B3");
        Color fnTeal = Color.decode("#00627A");
        lightChild.setAttributes(DefaultLanguageHighlighterColors.KEYWORD,
                new TextAttributes(keywordBlue, null, null, null, Font.PLAIN));
        lightChild.setAttributes(DefaultLanguageHighlighterColors.FUNCTION_DECLARATION,
                new TextAttributes(fnTeal, null, null, null, Font.PLAIN));
        lightChild.setAttributes(DefaultLanguageHighlighterColors.STATIC_METHOD,
                new TextAttributes(fnTeal, null, null, null, Font.ITALIC));
        lightChild.setAttributes(DefaultLanguageHighlighterColors.FUNCTION_CALL, new TextAttributes());

        // Without direct COMPACT_* attributes on Light, child fallbacks intercept parent lookup.
        assertEquals(keywordBlue,
                lightChild.getAttributes(CompactHighlighterColors.BUILTIN_TYPE).getForegroundColor());
        assertNull(lightChild.getAttributes(CompactHighlighterColors.CIRCUIT_CALL).getForegroundColor());

        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(LIGHT_SCHEME_RESOURCE)) {
            assertNotNull(stream);
            lightChild.readAttributes(JDOMUtil.load(stream));
        }

        EditorColorsScheme clonedCopy = (EditorColorsScheme) lightChild.clone();

        assertEquals(Color.decode("#007E8A"),
                clonedCopy.getAttributes(CompactHighlighterColors.BUILTIN_TYPE).getForegroundColor());
        assertEquals(fnTeal,
                clonedCopy.getAttributes(CompactHighlighterColors.CIRCUIT_CALL).getForegroundColor());
        assertEquals(Color.decode("#6B3FA0"),
                clonedCopy.getAttributes(CompactHighlighterColors.WITNESS_CALL).getForegroundColor());
        assertDistinctSemanticAttributes(clonedCopy, "Simulated Light");
    }

    public void testAllSchemeForegroundColorsMeetWcagContrast() throws Exception {
        Map<String, SchemeEntry> lightEntries = parseSchemeResource(LIGHT_SCHEME_RESOURCE);
        for (Map.Entry<String, SchemeEntry> entry : lightEntries.entrySet()) {
            String hex = entry.getValue().foreground();
            if (hex != null) {
                double ratio = contrastRatio(parseHexColor(hex), LIGHT_BG);
                assertTrue("Light contrast for " + entry.getKey() + " (#" + hex + ") was " + ratio,
                        ratio >= MIN_WCAG_AA_CONTRAST);
            }
        }

        Map<String, SchemeEntry> darkEntries = parseSchemeResource(DARK_SCHEME_RESOURCE);
        for (Map.Entry<String, SchemeEntry> entry : darkEntries.entrySet()) {
            String hex = entry.getValue().foreground();
            if (hex != null) {
                Color fg = parseHexColor(hex);
                assertDarkContrast(entry.getKey(), hex, fg, "Islands Dark", ISLANDS_DARK_BG);
                assertDarkContrast(entry.getKey(), hex, fg, "Dark", DARK_BG);
                assertDarkContrast(entry.getKey(), hex, fg, "Darcula", DARCULA_BG);
                assertDarkContrast(entry.getKey(), hex, fg, "High contrast", HIGH_CONTRAST_BG);
            }
        }
    }

    public void testUserSchemeOverridesTakePrecedence() {
        EditorColorsScheme base = EditorColorsManager.getInstance().getScheme("Default");
        assertNotNull(base);
        EditorColorsScheme custom = (EditorColorsScheme) base.clone();

        TextAttributes userOverride = new TextAttributes(Color.MAGENTA, null, null, null, Font.ITALIC);
        custom.setAttributes(CompactHighlighterColors.STRUCT_DECLARATION, userOverride);

        TextAttributes actual = custom.getAttributes(CompactHighlighterColors.STRUCT_DECLARATION);
        assertEquals(Color.MAGENTA, actual.getForegroundColor());
        assertEquals(Font.ITALIC, actual.getFontType());
    }

    private static void assertDistinctSemanticAttributes(EditorColorsScheme scheme, String schemeName) {
        TextAttributes keyword = scheme.getAttributes(CompactHighlighterColors.KEYWORD);
        TextAttributes builtinType = scheme.getAttributes(CompactHighlighterColors.BUILTIN_TYPE);
        TextAttributes structDecl = scheme.getAttributes(CompactHighlighterColors.STRUCT_DECLARATION);
        TextAttributes enumDecl = scheme.getAttributes(CompactHighlighterColors.ENUM_DECLARATION);
        TextAttributes typeRef = scheme.getAttributes(CompactHighlighterColors.TYPE_REFERENCE);
        TextAttributes typeParam = scheme.getAttributes(CompactHighlighterColors.TYPE_PARAMETER);
        TextAttributes paramDecl = scheme.getAttributes(CompactHighlighterColors.PARAMETER_DECLARATION);
        TextAttributes localDecl = scheme.getAttributes(CompactHighlighterColors.LOCAL_VARIABLE_DECLARATION);
        TextAttributes circuitDecl = scheme.getAttributes(CompactHighlighterColors.CIRCUIT_DECLARATION);
        TextAttributes circuitCall = scheme.getAttributes(CompactHighlighterColors.CIRCUIT_CALL);
        TextAttributes witnessDecl = scheme.getAttributes(CompactHighlighterColors.WITNESS_DECLARATION);
        TextAttributes witnessCall = scheme.getAttributes(CompactHighlighterColors.WITNESS_CALL);
        TextAttributes builtinFn = scheme.getAttributes(CompactHighlighterColors.BUILTIN_FUNCTION);
        TextAttributes ledgerDecl = scheme.getAttributes(CompactHighlighterColors.LEDGER_DECLARATION);
        TextAttributes ledgerUsage = scheme.getAttributes(CompactHighlighterColors.LEDGER_USAGE);
        TextAttributes ledgerWrite = scheme.getAttributes(CompactHighlighterColors.LEDGER_WRITE);

        for (TextAttributes attrs : new TextAttributes[]{
                builtinType, structDecl, enumDecl, typeRef, typeParam, paramDecl, localDecl,
                circuitDecl, circuitCall, witnessDecl, witnessCall, builtinFn, ledgerDecl, ledgerUsage, ledgerWrite
        }) {
            assertNotNull(schemeName + " must provide non-null TextAttributes", attrs);
            assertNotNull(schemeName + " must provide a foreground color", attrs.getForegroundColor());
        }

        assertNotEquals(schemeName + ": BUILTIN_TYPE must differ from KEYWORD",
                keyword.getForegroundColor(), builtinType.getForegroundColor());
        assertNotEquals(schemeName + ": STRUCT_DECLARATION must differ from LOCAL_VARIABLE_DECLARATION",
                structDecl.getForegroundColor(), localDecl.getForegroundColor());
        assertNotEquals(schemeName + ": WITNESS_DECLARATION must differ from CIRCUIT_DECLARATION",
                witnessDecl.getForegroundColor(), circuitDecl.getForegroundColor());
        assertNotEquals(schemeName + ": WITNESS_CALL must differ from CIRCUIT_CALL",
                witnessCall.getForegroundColor(), circuitCall.getForegroundColor());
        assertNotEquals(schemeName + ": LEDGER_WRITE must differ from LEDGER_USAGE",
                ledgerWrite, ledgerUsage);
        assertEquals(schemeName + ": LEDGER_WRITE should underline mutations",
                EffectType.LINE_UNDERSCORE, ledgerWrite.getEffectType());
    }

    private static void assertDarkContrast(String key, String hex, Color fg, String schemeName, Color bg) {
        double ratio = contrastRatio(fg, bg);
        assertTrue(schemeName + " contrast for " + key + " (#" + hex + ") was " + ratio,
                ratio >= MIN_WCAG_AA_CONTRAST);
    }

    private static Map<String, Set<String>> parsePluginXmlAdditionalTextAttributes() throws Exception {
        ClassLoader classLoader = CompactDefaultColorSchemesTest.class.getClassLoader();
        try (InputStream stream = classLoader.getResourceAsStream("META-INF/plugin.xml")) {
            assertNotNull("Missing META-INF/plugin.xml on classpath", stream);
            Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(stream);
            NodeList nodes = document.getElementsByTagName("additionalTextAttributes");
            Map<String, Set<String>> filesByScheme = new LinkedHashMap<>();
            for (int i = 0; i < nodes.getLength(); i++) {
                if (nodes.item(i) instanceof Element el) {
                    String scheme = el.getAttribute("scheme");
                    String file = el.getAttribute("file");
                    filesByScheme.computeIfAbsent(scheme, _ -> new LinkedHashSet<>()).add(file);
                }
            }
            return filesByScheme;
        }
    }

    private static Map<String, SchemeEntry> parseSchemeResource(String resourcePath) throws Exception {
        ClassLoader classLoader = CompactDefaultColorSchemesTest.class.getClassLoader();
        try (InputStream stream = classLoader.getResourceAsStream(resourcePath)) {
            assertNotNull("Missing color scheme resource on classpath: " + resourcePath, stream);
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            Document document = factory.newDocumentBuilder().parse(stream);
            Element root = document.getDocumentElement();
            assertEquals("list", root.getTagName());

            Map<String, SchemeEntry> entries = new LinkedHashMap<>();
            NodeList children = root.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                if (!(children.item(i) instanceof Element option) || !"option".equals(option.getTagName())) {
                    continue;
                }
                String keyName = option.getAttribute("name");
                entries.put(keyName, parseOptionValue(option));
            }
            return entries;
        }
    }

    private static SchemeEntry parseOptionValue(Element option) {
        String foreground = null;
        Integer fontType = null;
        Integer effectType = null;
        String effectColor = null;

        NodeList valueNodes = option.getElementsByTagName("value");
        if (valueNodes.getLength() > 0 && valueNodes.item(0) instanceof Element valueEl) {
            NodeList props = valueEl.getElementsByTagName("option");
            for (int i = 0; i < props.getLength(); i++) {
                if (props.item(i) instanceof Element prop) {
                    switch (prop.getAttribute("name")) {
                        case "FOREGROUND" -> foreground = prop.getAttribute("value");
                        case "FONT_TYPE" -> fontType = Integer.parseInt(prop.getAttribute("value"));
                        case "EFFECT_TYPE" -> effectType = Integer.parseInt(prop.getAttribute("value"));
                        case "EFFECT_COLOR" -> effectColor = prop.getAttribute("value");
                        default -> {
                        }
                    }
                }
            }
        }
        return new SchemeEntry(foreground, fontType, effectType, effectColor);
    }

    private static Color parseHexColor(String hex) {
        int rgb = Integer.parseInt(hex, 16);
        return new Color(rgb);
    }

    private static double contrastRatio(Color c1, Color c2) {
        double l1 = relativeLuminance(c1);
        double l2 = relativeLuminance(c2);
        double lighter = Math.max(l1, l2);
        double darker = Math.min(l1, l2);
        return (lighter + 0.05) / (darker + 0.05);
    }

    private static double relativeLuminance(Color c) {
        double r = linearize(c.getRed() / 255.0);
        double g = linearize(c.getGreen() / 255.0);
        double b = linearize(c.getBlue() / 255.0);
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double linearize(double channel) {
        return channel <= 0.03928 ? channel / 12.92 : Math.pow((channel + 0.055) / 1.055, 2.4);
    }
}
