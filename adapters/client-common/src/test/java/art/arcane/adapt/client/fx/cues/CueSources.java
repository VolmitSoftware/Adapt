package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.platform.value.Id;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Reads the Java sources as text for the cue coverage and argument tests: the arguments each server cue call sends, and
 * the string literals each client cue's drawing can reach through the methods it calls.
 */
final class CueSources {
    static final Path ROOT = Path.of("..", "..").toAbsolutePath().normalize();
    private static final Path CLIENT = ROOT.resolve("adapters/client-common/src/main/java/art/arcane/adapt/client/fx");
    private static final List<Path> SERVER = List.of(ROOT.resolve("content/src/main/java"), ROOT.resolve("core/src/main/java"));
    /** The {@code FxArgs.Builder} setters and the key each names. */
    private static final Pattern ARG_WRITE = Pattern.compile(
            "\\.(number|integer|flag|vector|color|id|entity|text)\\(\\s*\"([^\"]+)\"");
    private static final Pattern HEADER = Pattern.compile(
            "(?m)^[ \\t]*(?:@\\w+(?:\\([^)]*\\))?\\s+)*(?:(?:public|protected|private|static|final|synchronized|abstract|default)\\s+)*"
                    + "(?:<[^>]+>\\s+)?([\\w.$<>\\[\\]?]+(?:<[^;{}()]*>)?)\\s+(\\w+)\\s*\\(");
    private static final Pattern TYPE = Pattern.compile("\\b(?:class|record|interface|enum)\\s+(\\w+)");
    private static final Pattern IMPORT = Pattern.compile("(?m)^import\\s+(static\\s+)?([\\w.]+)\\s*;");
    private static final Pattern PACKAGE = Pattern.compile("(?m)^package\\s+([\\w.]+)\\s*;");
    private static final Pattern LITERAL = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern PLAIN_CALL = Pattern.compile("(?<![\\w.$])(\\w+)\\s*\\(");
    private static final Pattern TYPE_CALL = Pattern.compile("\\b([A-Z]\\w*)\\s*\\.\\s*(\\w+)\\s*\\(");
    private static final Pattern MEMBER_CALL = Pattern.compile("\\b[a-z]\\w*\\s*\\.\\s*(\\w+)\\s*\\(");
    private static final Pattern REFERENCE = Pattern.compile("\\b([A-Z]\\w*|this)?\\s*::\\s*(\\w+)");
    private static final Pattern REGISTRATION = Pattern.compile("(\\w+|new\\s+CueSet\\(\\s*\"(\\w+)\"\\s*\\))\\s*\\.\\s*(cue|timed|hard)\\(\\s*\"([^\"]+)\"\\s*,");
    private static final Pattern SEND = Pattern.compile("(?:\\bnew\\s+FxCue|\\bFxCue\\s*\\.\\s*of)\\s*\\(");
    /** A constant that says it is a cue, by a {@code CUE_} name or by the {@code Cues} class holding it. */
    private static final Pattern CUE_NAME = Pattern.compile("\\b(?:[A-Z]\\w*\\.)*(?:CUE_[A-Z_0-9]+|Cues\\.[A-Z][A-Z_0-9]*)\\b");
    private static final Set<String> KEYWORDS = Set.of("if", "for", "while", "switch", "catch", "return", "new", "else",
            "throw", "case", "synchronized", "try", "do", "assert", "super", "this", "yield");

    /** One source file with its comments blanked out, so offsets still match the file. */
    record Source(Path path, String name, String pkg, String text, Map<String, String> imports, List<String> statics,
                  Map<String, List<Body>> methods) {
        @Override
        public boolean equals(Object other) {
            return this == other;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }
    }

    /** A method body: {@code open} is its opening brace, {@code close} the matching one. */
    record Body(Source source, String name, int open, int close) {
        String text() {
            return source.text.substring(open, close + 1);
        }

        @Override
        public boolean equals(Object other) {
            return this == other;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }
    }

    /** One server cue call: the cue it names, the keys it may send with the setter each uses, and where it is. */
    record Call(Id cue, Map<String, String> keys, String site) {
    }

    /** One client registration: the skill its cue set names when it can be read, the cue name and its drawing. */
    record Registration(Source source, String skill, String name, String drawing) {
    }

    private final Map<String, Source> client = new LinkedHashMap<>();
    private final Map<String, Source> clientTypes = new HashMap<>();
    private final List<Source> server = new ArrayList<>();

    private CueSources() {
    }

    static CueSources read() {
        CueSources sources = new CueSources();
        for (Path file : javaFiles(List.of(CLIENT))) {
            Source source = source(file);
            sources.client.put(source.name, source);
            Matcher type = TYPE.matcher(source.text);
            while (type.find()) {
                sources.clientTypes.putIfAbsent(type.group(1), source);
            }
        }
        for (Path file : javaFiles(SERVER)) {
            sources.server.add(source(file));
        }
        return sources;
    }

    private static List<Path> javaFiles(List<Path> roots) {
        List<Path> files = new ArrayList<>();
        for (Path root : roots) {
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter((Path path) -> path.toString().endsWith(".java")).sorted().forEach(files::add);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }
        return files;
    }

    private static Source source(Path file) {
        String text;
        try {
            text = strip(Files.readString(file));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        String name = file.getFileName().toString().replace(".java", "");
        Matcher pkg = PACKAGE.matcher(text);
        Map<String, String> imports = new HashMap<>();
        List<String> statics = new ArrayList<>();
        Matcher imported = IMPORT.matcher(text);
        while (imported.find()) {
            String target = imported.group(2);
            if (imported.group(1) != null) {
                statics.add(target);
            } else {
                imports.put(target.substring(target.lastIndexOf('.') + 1), target);
            }
        }
        Map<String, List<Body>> methods = new HashMap<>();
        Source source = new Source(file, name, pkg.find() ? pkg.group(1) : "", text, imports, statics, methods);
        Matcher header = HEADER.matcher(text);
        while (header.find()) {
            if (KEYWORDS.contains(header.group(1)) || KEYWORDS.contains(header.group(2))) {
                continue;
            }
            int params = close(text, header.end() - 1);
            if (params < 0) {
                continue;
            }
            int at = params + 1;
            while (at < text.length() && text.charAt(at) != '{' && text.charAt(at) != ';' && text.charAt(at) != '=') {
                at++;
            }
            if (at < text.length() && text.charAt(at) == '{') {
                int end = close(text, at);
                if (end > at) {
                    methods.computeIfAbsent(header.group(2), (String ignored) -> new ArrayList<>())
                            .add(new Body(source, header.group(2), at, end));
                }
            }
        }
        return source;
    }

    /** The text with comments replaced by spaces; string and character literals stay. */
    static String strip(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int at = 0;
        while (at < text.length()) {
            char c = text.charAt(at);
            if (c == '/' && at + 1 < text.length() && text.charAt(at + 1) == '/') {
                while (at < text.length() && text.charAt(at) != '\n') {
                    out.append(' ');
                    at++;
                }
            } else if (c == '/' && at + 1 < text.length() && text.charAt(at + 1) == '*') {
                int end = text.indexOf("*/", at + 2);
                end = end < 0 ? text.length() : end + 2;
                for (; at < end; at++) {
                    out.append(text.charAt(at) == '\n' ? '\n' : ' ');
                }
            } else if (c == '"' || c == '\'') {
                int end = literalEnd(text, at);
                out.append(text, at, end);
                at = end;
            } else {
                out.append(c);
                at++;
            }
        }
        return out.toString();
    }

    /** The index just past the string, text block or character literal starting at {@code at}. */
    private static int literalEnd(String text, int at) {
        char quote = text.charAt(at);
        if (quote == '"' && text.startsWith("\"\"\"", at)) {
            int end = text.indexOf("\"\"\"", at + 3);
            return end < 0 ? text.length() : end + 3;
        }
        int index = at + 1;
        while (index < text.length() && text.charAt(index) != quote) {
            index += text.charAt(index) == '\\' ? 2 : 1;
        }
        return Math.min(text.length(), index + 1);
    }

    /** The index of the bracket closing the one at {@code open}, or -1. */
    static int close(String text, int open) {
        char start = text.charAt(open);
        char end = start == '(' ? ')' : start == '{' ? '}' : ']';
        int depth = 0;
        int at = open;
        while (at < text.length()) {
            char c = text.charAt(at);
            if (c == '"' || c == '\'') {
                at = literalEnd(text, at);
                continue;
            }
            if (c == start) {
                depth++;
            } else if (c == end && --depth == 0) {
                return at;
            }
            at++;
        }
        return -1;
    }

    /** The top-level comma-separated arguments between the bracket at {@code open} and its match. */
    static List<String> arguments(String text, int open) {
        int end = close(text, open);
        List<String> parts = new ArrayList<>();
        if (end < 0) {
            return parts;
        }
        int depth = 0;
        int from = open + 1;
        int at = open + 1;
        while (at < end) {
            char c = text.charAt(at);
            if (c == '"' || c == '\'') {
                at = literalEnd(text, at);
                continue;
            }
            if (c == '(' || c == '{' || c == '[') {
                depth++;
            } else if (c == ')' || c == '}' || c == ']') {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(text.substring(from, at).trim());
                from = at + 1;
            }
            at++;
        }
        String last = text.substring(from, end).trim();
        if (!last.isEmpty()) {
            parts.add(last);
        }
        return parts;
    }

    /** Every client registration of a coded cue that names its cue with a literal. */
    List<Registration> registrations() {
        Map<String, String> skills = skillsByClass();
        List<Registration> found = new ArrayList<>();
        for (Source source : client.values()) {
            Matcher registration = REGISTRATION.matcher(source.text);
            while (registration.find()) {
                String receiver = registration.group(1);
                String skill = registration.group(2);
                if (skill == null) {
                    Matcher local = Pattern.compile("\\bCueSet\\s+" + Pattern.quote(receiver) + "\\s*=\\s*new\\s+CueSet\\(\\s*\"(\\w+)\"")
                            .matcher(source.text);
                    skill = local.find() ? local.group(1) : skills.get(source.name);
                }
                int open = source.text.indexOf('(', registration.start(3));
                List<String> parts = arguments(source.text, open);
                found.add(new Registration(source, skill, registration.group(4), parts.size() > 2 ? parts.get(2) : ""));
            }
        }
        return found;
    }

    /** The skill whose cue set each client class registers into, followed from SkillCues through register calls. */
    private Map<String, String> skillsByClass() {
        Map<String, String> skills = new HashMap<>();
        Source root = client.get("SkillCues");
        Matcher direct = Pattern.compile("(\\w+)\\.register\\(new CueSet\\(\"(\\w+)\"\\)\\)").matcher(root.text);
        Deque<String> pending = new ArrayDeque<>();
        while (direct.find()) {
            if (skills.putIfAbsent(direct.group(1), direct.group(2)) == null) {
                pending.add(direct.group(1));
            }
        }
        Pattern handOff = Pattern.compile("\\b([A-Z]\\w*)\\.register\\w*\\(\\s*cues\\s*[,)]");
        while (!pending.isEmpty()) {
            String owner = pending.poll();
            Source source = client.get(owner);
            if (source == null) {
                continue;
            }
            Matcher call = handOff.matcher(source.text);
            while (call.find()) {
                if (skills.putIfAbsent(call.group(1), skills.get(owner)) == null) {
                    pending.add(call.group(1));
                }
            }
        }
        return skills;
    }

    /** Every string literal the drawing reaches: its own text and the bodies of the client methods it calls. */
    Set<String> literals(Registration registration) {
        Set<String> literals = new HashSet<>();
        Set<Body> seen = new HashSet<>();
        Deque<Body> pending = new ArrayDeque<>();
        collect(registration.source, registration.drawing, literals, seen, pending);
        while (!pending.isEmpty()) {
            Body body = pending.poll();
            collect(body.source, body.text(), literals, seen, pending);
        }
        return literals;
    }

    private void collect(Source source, String text, Set<String> literals, Set<Body> seen, Deque<Body> pending) {
        Matcher literal = LITERAL.matcher(text);
        while (literal.find()) {
            literals.add(literal.group(1));
        }
        Matcher plain = PLAIN_CALL.matcher(text);
        while (plain.find()) {
            queue(source.methods.get(plain.group(1)), seen, pending);
        }
        Matcher typed = TYPE_CALL.matcher(text);
        while (typed.find()) {
            Source owner = clientTypes.get(typed.group(1));
            if (owner != null) {
                queue(owner.methods.get(typed.group(2)), seen, pending);
            }
        }
        Matcher member = MEMBER_CALL.matcher(text);
        Source kit = client.get("CueKit");
        while (member.find()) {
            queue(kit.methods.get(member.group(1)), seen, pending);
        }
        Matcher reference = REFERENCE.matcher(text);
        while (reference.find()) {
            Source owner = reference.group(1) == null || reference.group(1).equals("this") ? source
                    : clientTypes.get(reference.group(1));
            if (owner != null) {
                queue(owner.methods.get(reference.group(2)), seen, pending);
            }
        }
    }

    private static void queue(List<Body> bodies, Set<Body> seen, Deque<Body> pending) {
        if (bodies == null) {
            return;
        }
        for (Body body : bodies) {
            if (seen.add(body)) {
                pending.add(body);
            }
        }
    }

    /**
     * Every server {@code new FxCue(id, args)} whose cue resolves and whose arguments are written where the call can be
     * read: inline on a builder, or on a builder variable in the same method.
     */
    List<Call> calls() {
        List<Call> calls = new ArrayList<>();
        for (Source source : server) {
            int at = source.text.indexOf("new FxCue(");
            while (at >= 0) {
                int open = at + "new FxCue".length();
                List<String> parts = arguments(source.text, open);
                Id cue = parts.isEmpty() ? null : resolve(source, parts.get(0));
                Map<String, String> keys = parts.size() < 2 ? Map.of() : keys(source, at, parts.get(1));
                if (cue != null && keys != null) {
                    int line = 1 + (int) source.text.substring(0, at).chars().filter((int c) -> c == '\n').count();
                    calls.add(new Call(cue, keys, source.name + ".java:" + line));
                }
                at = source.text.indexOf("new FxCue(", at + 1);
            }
        }
        return calls;
    }

    /** Every cue the server sources name, whether they send it or only declare it, with the first place that does. */
    Map<Id, String> named() {
        Map<Id, String> named = new LinkedHashMap<>();
        for (Source source : server) {
            Matcher send = SEND.matcher(source.text);
            while (send.find()) {
                List<String> parts = arguments(source.text, send.end() - 1);
                if (!parts.isEmpty()) {
                    name(named, source, parts.get(0), send.start());
                }
            }
            Matcher constant = CUE_NAME.matcher(source.text);
            while (constant.find()) {
                name(named, source, constant.group(), constant.start());
            }
        }
        return named;
    }

    private static void name(Map<Id, String> named, Source source, String expression, int at) {
        Id cue = resolve(source, expression);
        if (cue != null && !named.containsKey(cue)) {
            int line = 1 + (int) source.text.substring(0, at).chars().filter((int c) -> c == '\n').count();
            named.put(cue, source.name + ".java:" + line);
        }
    }

    /**
     * Server cue fallbacks that reach clients which drew the cue: a fallback, or a method of its class it calls, that
     * opens a display for {@code EVERYONE} or starts a cue of its own. Emitters and timelines a fallback opens are
     * already kept off those clients; displays and nested cues are not.
     */
    List<String> fallbackLeaks() {
        Pattern leak = Pattern.compile("\\bEVERYONE\\b|(?<![\\w.])cue\\(|\\bFx\\.cue\\(|\\bFx\\.attach\\w*\\(|BlockFling\\.launchFx\\(");
        Pattern lambda = Pattern.compile("^\\(?\\s*(?:FxEmitter\\s+)?\\w+\\s*\\)?\\s*->");
        Pattern reference = Pattern.compile("^(?:this|\\w+)::(\\w+)$");
        Pattern call = Pattern.compile("(?<![\\w.])(?:Fx\\.)?cue\\(");
        List<String> leaks = new ArrayList<>();
        for (Source source : server) {
            Matcher cue = call.matcher(source.text);
            while (cue.find()) {
                List<String> parts = arguments(source.text, cue.end() - 1);
                if (parts.size() < 4) {
                    continue;
                }
                String last = parts.get(parts.size() - 1);
                StringBuilder fallback = new StringBuilder();
                Matcher named = reference.matcher(last);
                if (lambda.matcher(last).find()) {
                    fallback.append(last);
                } else if (named.matches()) {
                    for (Body body : source.methods.getOrDefault(named.group(1), List.of())) {
                        fallback.append(body.text());
                    }
                } else {
                    continue;
                }
                StringBuilder reached = new StringBuilder(fallback);
                Matcher helper = PLAIN_CALL.matcher(fallback);
                while (helper.find()) {
                    if (!helper.group(1).equals("cue")) {
                        for (Body body : source.methods.getOrDefault(helper.group(1), List.of())) {
                            reached.append(body.text());
                        }
                    }
                }
                if (leak.matcher(reached).find()) {
                    int line = 1 + (int) source.text.substring(0, cue.start()).chars().filter((int c) -> c == '\n').count();
                    leaks.add(source.name + ".java:" + line);
                }
            }
        }
        return leaks;
    }

    /** The keys an argument expression writes, or null when they are written somewhere this cannot follow. */
    private static Map<String, String> keys(Source source, int at, String expression) {
        Map<String, String> keys = new LinkedHashMap<>();
        if (expression.equals("FxArgs.EMPTY")) {
            return keys;
        }
        if (expression.startsWith("FxArgs.builder()")) {
            writes(expression, keys);
            return keys;
        }
        Matcher variable = Pattern.compile("^(\\w+)(?:\\s*\\.\\s*build\\(\\))?$").matcher(expression);
        Body method = enclosing(source, at);
        if (!variable.matches() || method == null) {
            return null;
        }
        String body = method.text();
        Matcher use = Pattern.compile("\\b" + Pattern.quote(variable.group(1)) + "\\b\\s*(=|\\.)").matcher(body);
        boolean built = false;
        while (use.find()) {
            int end = statementEnd(body, use.start());
            String statement = body.substring(use.start(), end);
            built |= statement.contains("FxArgs.builder()");
            writes(statement, keys);
        }
        return built ? keys : null;
    }

    private static void writes(String text, Map<String, String> keys) {
        Matcher write = ARG_WRITE.matcher(text);
        while (write.find()) {
            keys.putIfAbsent(write.group(2), write.group(1));
        }
    }

    private static int statementEnd(String text, int from) {
        int depth = 0;
        int at = from;
        while (at < text.length()) {
            char c = text.charAt(at);
            if (c == '"' || c == '\'') {
                at = literalEnd(text, at);
                continue;
            }
            if (c == '(' || c == '{' || c == '[') {
                depth++;
            } else if (c == ')' || c == '}' || c == ']') {
                if (--depth < 0) {
                    return at;
                }
            } else if (c == ';' && depth == 0) {
                return at;
            }
            at++;
        }
        return text.length();
    }

    private static Body enclosing(Source source, int at) {
        Body best = null;
        for (List<Body> bodies : source.methods.values()) {
            for (Body body : bodies) {
                if (body.open < at && at < body.close && (best == null || body.open > best.open)) {
                    best = body;
                }
            }
        }
        return best;
    }

    /** The cue id an expression names: an {@code Id} literal, a constant, or a one-string factory call. */
    private static Id resolve(Source source, String expression) {
        Matcher literal = Pattern.compile("^Id\\.adapt\\(\\s*\"([^\"]+)\"\\s*\\)$").matcher(expression);
        if (literal.matches()) {
            return Id.adapt(literal.group(1));
        }
        Matcher factory = Pattern.compile("^([A-Z][\\w.]*)\\.(\\w+)\\(\\s*\"([^\"]+)\"\\s*\\)$").matcher(expression);
        if (factory.matches()) {
            Class<?> owner = type(source, factory.group(1));
            if (owner == null) {
                return null;
            }
            try {
                Method method = owner.getDeclaredMethod(factory.group(2), String.class);
                method.setAccessible(true);
                return Modifier.isStatic(method.getModifiers()) && method.invoke(null, factory.group(3)) instanceof Id id ? id : null;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                return null;
            }
        }
        Matcher qualified = Pattern.compile("^([A-Z][\\w.]*)\\.([A-Z][A-Z_0-9]*)$").matcher(expression);
        if (qualified.matches()) {
            return constant(type(source, qualified.group(1)), qualified.group(2));
        }
        if (expression.matches("^[A-Z][A-Z_0-9]*$")) {
            for (String imported : source.statics) {
                if (imported.endsWith("." + expression)) {
                    return constant(load(imported.substring(0, imported.lastIndexOf('.'))), expression);
                }
            }
            Id own = constant(load(source.pkg + "." + source.name), expression);
            if (own != null) {
                return own;
            }
        }
        return null;
    }

    private static Class<?> type(Source source, String dotted) {
        String[] parts = dotted.split("\\.");
        String outer = source.imports.getOrDefault(parts[0], source.pkg + "." + parts[0]);
        StringBuilder name = new StringBuilder(outer);
        for (int index = 1; index < parts.length; index++) {
            name.append('$').append(parts[index]);
        }
        Class<?> found = load(name.toString());
        return found != null || parts.length > 1 ? found : load(source.pkg + "." + source.name + "$" + parts[0]);
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name, true, CueSources.class.getClassLoader());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            return null;
        }
    }

    private static Id constant(Class<?> owner, String field) {
        if (owner == null) {
            return null;
        }
        try {
            Field declared = owner.getDeclaredField(field);
            declared.setAccessible(true);
            return Modifier.isStatic(declared.getModifiers()) && declared.get(null) instanceof Id id ? id : null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            return null;
        }
    }

    /** Entries of a tab-separated list under the test resources, skipping blank lines and {@code #} comments. */
    static List<String[]> table(String resource) {
        List<String[]> rows = new ArrayList<>();
        try (java.io.InputStream in = CueSources.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing test resource " + resource);
            }
            for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
                String trimmed = line.strip();
                if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                    rows.add(trimmed.split("\t"));
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return rows;
    }

    /** The values of one column of {@link #table}, in order. */
    static Set<String> column(List<String[]> rows, String kind, int column) {
        Set<String> values = new LinkedHashSet<>();
        for (String[] row : rows) {
            if (row[0].equals(kind) && row.length > column) {
                values.add(row[column]);
            }
        }
        return values;
    }
}
