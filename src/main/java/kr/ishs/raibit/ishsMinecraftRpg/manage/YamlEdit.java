package kr.ishs.raibit.ishsMinecraftRpg.manage;

import org.yaml.snakeyaml.DumperOptions.ScalarStyle;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.CollectionNode;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.Tag;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * YAML 글에서 값 하나만 바꾼다. 파일을 다시 쓰지 않고 그 값이 있는 글자만 갈아 끼우므로 주석, 줄바꿈, 순서가 그대로 남는다.
 */
public final class YamlEdit {

    private YamlEdit() {}

    /** 형식이 잘못된 글이면 몇 번째 줄이 문제인지 적어 {@link IllegalArgumentException} 을 던진다 */
    public static Object parse(String text) {
        try {
            return new Yaml(new SafeConstructor(new LoaderOptions())).load(text);
        } catch (YAMLException e) {
            throw new IllegalArgumentException("YAML 형식이 잘못되었습니다: " + e.getMessage(), e);
        }
    }

    /** 점으로 이은 경로의 값. 없으면 {@link IllegalArgumentException} */
    public static Object get(String text, String path) {
        node(text, path); // 없는 경로면 쓸 수 있는 이름을 알려 준다
        return at(parse(text), path);
    }

    /**
     * 경로의 값을 바꾼 글을 돌려준다. 원래 값과 종류가 달라지면(숫자 자리에 글자 등) 거절한다.
     *
     * @param value 사람이 입력한 그대로의 값. 원래 값이 글자면 따옴표 없이 적어도 된다
     */
    public static String set(String text, String path, String value) {
        Node node = node(text, path);
        if (node instanceof CollectionNode<?> c && c.getFlowStyle() != org.yaml.snakeyaml.DumperOptions.FlowStyle.FLOW) {
            throw new IllegalArgumentException(path + " 은(는) 여러 줄짜리 항목입니다. 아래 항목을 고르거나 파일을 통째로 고쳐 주세요.");
        }
        if (node instanceof ScalarNode s && (s.getScalarStyle() == ScalarStyle.LITERAL || s.getScalarStyle() == ScalarStyle.FOLDED)) {
            throw new IllegalArgumentException(path + " 은(는) 여러 줄짜리 글입니다. 파일을 통째로 고쳐 주세요.");
        }
        int start = text.offsetByCodePoints(0, node.getStartMark().getIndex());
        int end = text.offsetByCodePoints(0, node.getEndMark().getIndex());
        String written = write(node, path, value);
        if (start == end && start > 0 && text.charAt(start - 1) == ':') written = " " + written; // 비어 있던 값
        String result = text.substring(0, start) + written + text.substring(end);

        // 고친 자리 말고는 아무것도 달라지지 않았는지 확인한다
        Object before = parse(text);
        Object after = parse(result);
        put(before, path, at(after, path));
        if (!Objects.equals(before, after)) throw new IllegalArgumentException(path + " 만 따로 바꿀 수 없습니다. 파일을 통째로 고쳐 주세요.");
        return result;
    }

    private static String write(Node node, String path, String value) {
        if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) throw new IllegalArgumentException("값은 한 줄로 적어 주세요.");
        String raw = value.trim();
        if (node instanceof CollectionNode<?>) {
            Object parsed = parse(raw);
            if (node instanceof MappingNode ? !(parsed instanceof Map) : !(parsed instanceof List)) {
                throw new IllegalArgumentException(path + " 은(는) " + (node instanceof MappingNode ? "{이름: 값}" : "[값, 값]") + " 모양이어야 합니다.");
            }
            return raw;
        }
        Tag tag = node.getTag();
        if (Tag.STR.equals(tag)) {
            if (raw.length() >= 2 && raw.startsWith("\"") && raw.endsWith("\"") && parsesToText(raw)) return raw;
            return quote(value);
        }
        Object parsed = parse(raw);
        if (Tag.BOOL.equals(tag) && !(parsed instanceof Boolean)) throw new IllegalArgumentException(path + " 은(는) true 또는 false 여야 합니다.");
        if ((Tag.INT.equals(tag) || Tag.FLOAT.equals(tag)) && !(parsed instanceof Number)) {
            throw new IllegalArgumentException(path + " 은(는) 숫자여야 합니다.");
        }
        return raw;
    }

    private static boolean parsesToText(String raw) {
        try {
            return parse(raw) instanceof String;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\t", "\\t") + "\"";
    }

    private static Node node(String text, String path) {
        Node node;
        try {
            node = new Yaml().compose(new StringReader(text));
        } catch (YAMLException e) {
            throw new IllegalArgumentException("YAML 형식이 잘못되었습니다: " + e.getMessage(), e);
        }
        StringBuilder walked = new StringBuilder();
        for (String key : path.split("\\.")) {
            Node next = null;
            List<String> names = new ArrayList<>();
            if (node instanceof MappingNode map) {
                for (NodeTuple entry : map.getValue()) {
                    if (!(entry.getKeyNode() instanceof ScalarNode name)) continue;
                    names.add(name.getValue());
                    if (name.getValue().equals(key)) next = entry.getValueNode();
                }
            }
            if (next == null) {
                throw new IllegalArgumentException("'" + path + "' 항목이 없습니다."
                        + (names.isEmpty() ? "" : " " + (walked.isEmpty() ? "" : walked + " 아래에 ") + "있는 이름: " + String.join(", ", names)));
            }
            node = next;
            if (!walked.isEmpty()) walked.append('.');
            walked.append(key);
        }
        return node;
    }

    private static Object at(Object root, String path) {
        for (String key : path.split("\\.")) root = root instanceof Map<?, ?> map ? map.get(keyOf(map, key)) : null;
        return root;
    }

    @SuppressWarnings("unchecked")
    private static void put(Object root, String path, Object value) {
        int dot = path.lastIndexOf('.');
        Object parent = dot < 0 ? root : at(root, path.substring(0, dot));
        Map<Object, Object> map = (Map<Object, Object>) parent;
        map.put(keyOf(map, path.substring(dot + 1)), value);
    }

    /** YAML 에서 숫자나 참/거짓으로 읽히는 이름(1: ...)도 글자로 찾는다 */
    private static Object keyOf(Map<?, ?> map, String key) {
        for (Object k : map.keySet()) if (String.valueOf(k).equals(key)) return k;
        return key;
    }
}
