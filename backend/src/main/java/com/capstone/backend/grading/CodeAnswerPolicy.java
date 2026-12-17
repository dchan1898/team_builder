package com.capstone.backend.grading;

import java.util.Set;
import java.util.regex.Pattern;

/** Local grading restriction for the 48 SHORT_CODE/LONG_CODE questions in the reviewed bank. */
final class CodeAnswerPolicy {
    private CodeAnswerPolicy() {}

    private static final Set<String> CODE_QUESTIONS = Set.of(
        "Q-PY-BAS-01-011", "Q-PY-BAS-01-018", "Q-PY-BAS-02-011",
        "Q-PY-BAS-02-013", "Q-PY-BAS-02-014", "Q-PY-BAS-02-015",
        "Q-PY-BAS-02-017", "Q-PY-BAS-02-018", "Q-PY-BAS-02-019",
        "Q-PY-BEG-01-012", "Q-PY-BEG-01-013", "Q-PY-BEG-02-011",
        "Q-PY-BEG-02-013", "Q-PY-BEG-02-015", "Q-PY-BEG-02-018",
        "Q-PY-BEG-02-020", "Q-PY-BEG-03-012", "Q-PY-BEG-03-015",
        "Q-PY-BEG-03-016", "Q-PY-BEG-03-018", "Q-PY-BEG-03-019",
        "Q-PY-INT-01-013", "Q-PY-INT-01-014", "Q-PY-INT-01-015",
        "Q-PY-INT-01-016", "Q-PY-INT-01-017", "Q-PY-INT-01-018",
        "Q-PY-INT-01-019", "Q-PY-INT-01-020", "Q-PY-INT-02-011",
        "Q-PY-INT-02-012", "Q-PY-INT-02-014", "Q-PY-INT-02-015",
        "Q-PY-INT-02-018", "Q-PY-INT-02-020", "Q-PY-INT-03-011",
        "Q-PY-INT-03-012", "Q-PY-INT-03-014", "Q-PY-INT-03-017",
        "Q-PY-INT-03-018", "Q-PY-ADV-01-011", "Q-PY-ADV-01-014",
        "Q-PY-ADV-01-016", "Q-PY-ADV-01-020", "Q-PY-ADV-02-011",
        "Q-PY-ADV-02-014", "Q-PY-ADV-02-016", "Q-PY-ADV-02-019"
    );
    // These two code-format questions also explicitly have explanatory reference answers.
    private static final Set<String> MIXED = Set.of("Q-PY-BAS-02-013", "Q-PY-BAS-02-018");
    private static final Pattern HANGUL = Pattern.compile("\\p{IsHangul}");
    private static final String HANGUL_IDENTIFIER =
        "(?<![\\p{L}\\p{N}_])(?=[\\p{L}\\p{N}_]*\\p{IsHangul})[\\p{L}_][\\p{L}\\p{N}_]*";
    private static final Pattern CODE_CONTEXT = Pattern.compile(
        HANGUL_IDENTIFIER + "\\s*(?==)"
        + "|" + HANGUL_IDENTIFIER + "\\s*[+*/%<>!\\-]+\\s*(?=[0-9A-Za-z_])"
        + "|[A-Za-z0-9_)]\\s*[=+*/%<>!\\-]+\\s*" + HANGUL_IDENTIFIER
        + "|" + HANGUL_IDENTIFIER + "\\s*(?=[(\\[])"
        + "|[A-Za-z_]\\w*\\s*[(\\[]\\s*" + HANGUL_IDENTIFIER
        + "|\\b(?:def|class|for|as|import|return)\\s+" + HANGUL_IDENTIFIER);
    private static final Pattern INLINE_CODE = Pattern.compile("(?s)\u0060{1,3}([^\\u0060]+)\u0060{1,3}");
    private static final Pattern F_EXPRESSION = Pattern.compile("(?<!\\{)\\{([^{}]*)\\}(?!\\})");

    static boolean applies(GradingQuestion question) {
        return CODE_QUESTIONS.contains(question.questionId());
    }

    static boolean rejects(GradingQuestion question, String answer) {
        if (answer == null || !applies(question)) return false;
        String code = outsideLiterals(answer);
        if (!MIXED.contains(question.questionId())) return HANGUL.matcher(code).find();
        var spans = INLINE_CODE.matcher(answer);
        while (spans.find()) {
            if (HANGUL.matcher(outsideLiterals(spans.group(1))).find()) return true;
        }
        var tokens = CODE_CONTEXT.matcher(code);
        while (tokens.find()) {
            if (HANGUL.matcher(tokens.group()).find()) return true;
        }
        return false;
    }

    // Mask Python string data and comments, but keep f-string replacement expressions.
    // Korean text required as a string literal is not a variable/function identifier.
    private static String outsideLiterals(String source) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < source.length();) {
            char ch = source.charAt(i);
            if (ch == '#') {
                while (i < source.length() && source.charAt(i) != '\n') i++;
                out.append(' ');
            } else if (ch == '\'' || ch == '"') {
                int prefixStart = i;
                while (prefixStart > 0 && "rRuUbBfF".indexOf(source.charAt(prefixStart - 1)) >= 0) prefixStart--;
                boolean formatted = source.substring(prefixStart, i).toLowerCase(java.util.Locale.ROOT).contains("f");
                String delimiter = source.startsWith(String.valueOf(ch).repeat(3), i)
                    ? String.valueOf(ch).repeat(3) : String.valueOf(ch);
                i += delimiter.length();
                int start = i;
                while (i < source.length() && !source.startsWith(delimiter, i)) {
                    if (source.charAt(i) == '\\' && i + 1 < source.length()) i += 2;
                    else i++;
                }
                if (formatted) {
                    var expressions = F_EXPRESSION.matcher(source.substring(start, i));
                    while (expressions.find()) out.append(' ').append(outsideLiterals(expressions.group(1)));
                }
                // If a quote is unclosed, leave the remaining content visible to validation.
                if (i == source.length()) out.append(source.substring(start));
                else i += delimiter.length();
                out.append(' ');
            } else {
                out.append(ch);
                i++;
            }
        }
        return out.toString();
    }
}
