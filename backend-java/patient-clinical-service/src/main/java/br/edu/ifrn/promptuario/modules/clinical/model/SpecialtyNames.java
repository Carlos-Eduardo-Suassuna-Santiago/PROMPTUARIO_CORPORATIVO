package br.edu.ifrn.promptuario.modules.clinical.model;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class SpecialtyNames {
    public static final List<String> OPTIONS = List.of(
            "Cardiologia", "Clínica Geral", "Clínica Médica", "Dermatologia", "Endocrinologia", "Geriatria",
            "Ginecologia e Obstetrícia", "Neurologia", "Oftalmologia", "Oncologia", "Ortopedia e Traumatologia",
            "Pediatria", "Psiquiatria", "Urologia");

    private static final Pattern SPACES = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern ACCENTS = Pattern.compile("\\p{M}+");
    private static final Map<String, String> CANONICAL = OPTIONS.stream()
            .collect(Collectors.toUnmodifiableMap(SpecialtyNames::key, Function.identity()));
    private static final Comparator<String> LABEL_ORDER = Comparator
            .comparing((String label) -> label.equals(withoutAccents(label)))
            .thenComparing(label -> label.equals(label.toUpperCase(Locale.ROOT)))
            .thenComparing(Comparator.naturalOrder());

    private SpecialtyNames() {}

    public static String key(String name) {
        String key = withoutAccents(clean(name)).toLowerCase(Locale.ROOT);
        return key.equals("clinico geral") ? "clinica geral" : key;
    }

    public static String canonicalLabel(String name) {
        return CANONICAL.get(key(name));
    }

    public static String displayName(String name) {
        String cleaned = clean(name);
        return cleaned.isEmpty() ? null : CANONICAL.getOrDefault(key(cleaned), cleaned);
    }

    public static String preferredLabel(String first, String second) {
        return LABEL_ORDER.compare(first, second) <= 0 ? first : second;
    }

    private static String clean(String name) {
        return name == null ? "" : SPACES.matcher(Normalizer.normalize(name, Normalizer.Form.NFC))
                .replaceAll(" ").strip();
    }

    private static String withoutAccents(String name) {
        return ACCENTS.matcher(Normalizer.normalize(name, Normalizer.Form.NFD)).replaceAll("");
    }
}
