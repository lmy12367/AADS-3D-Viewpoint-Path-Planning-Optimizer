import java.nio.charset.StandardCharsets;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.*;
import java.io.*;

/**
 * Entry point for the AADS system.
 * This class reads a JSON instance from stdin, parses it into an Instance,
 * computes an initial greedy solution, refines it with a hybrid optimization
 * method,
 * and outputs the final solution as JSON.
 */
public class AADS {

    /**
     * Global random seed derived from the student ID.
     */
    public static final long SEED = 20808220L;

    /**
     * Program entry point.
     * Reads JSON input, builds the instance, computes solutions, and prints output.
     */
    public static void main(String[] args) {
        try {
            // Read full JSON input from stdin
            String jsonText = readAllFromStdin();
            if (jsonText == null || jsonText.isEmpty()) {
                return;
            }

            // Parse raw JSON text into an Object structure
            // Converts the input text into a generic JSON tree, which is later mapped into
            // a typed Instance.
            Object parsedRoot = new JsonParser(jsonText).parse();
            if (!(parsedRoot instanceof java.util.Map)) {
                throw new RuntimeException("Root JSON must be an object");
            }

            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> raw = (java.util.Map<String, Object>) parsedRoot;

            // Build instance from parsed JSON
            // Creates a strongly-typed problem representation (Instance) from the raw JSON
            // map.
            Instance instance = new InstanceBuilder(raw).build();

            // Compute initial greedy solution with 2-opt improvement
            // Generates a fast heuristic solution to serve as the starting point for
            // refinement.
            GreedySolution greedySeed = new GreedySolver2Opt().solve(instance);

            // Refine solution with hybrid optimization
            // Applies a GA-inspired metaheuristic combined with greedy and 2-opt ideas.
            HybridGreedy2OptGAInspired hybrid = new HybridGreedy2OptGAInspired();
            GreedySolution finalSolution = hybrid.solve(instance, greedySeed);

            // Output final solution as JSON
            // Converts the optimized solution into the AADS-required JSON output format.
            String outputJson = formatSolutionAsJson(finalSolution, instance);
            System.out.println(outputJson);

        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    /**
     * Reads all text from stdin and returns it as a single string.
     */
    private static String readAllFromStdin() throws IOException {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    /**
     * Converts a computed solution into the required JSON output format.
     *
     * @param sol the computed solution
     * @param ins the problem instance containing metadata
     * @return JSON string describing the solution
     */
    private static String formatSolutionAsJson(GreedySolution sol, Instance ins) {

        StringBuilder sb = new StringBuilder();
        sb.append("{\n");

        // Metadata section
        sb.append("  \"metadata\": {\n");
        sb.append("    \"num_viewpoints\": ").append(ins.getViewpoints().size()).append(",\n");
        sb.append("    \"objective\": {\n");
        sb.append("      \"distance\": ").append(String.format("%.2f", sol.totalDistance)).append(",\n");
        sb.append("      \"precision\": ").append(String.format("%.2f", sol.totalPrecision)).append("\n");

        sb.append("    }\n");
        sb.append("  },\n");

        // Sequence section
        sb.append("  \"sequence\": [\n");

        List<SequenceItem> seq = sol.sequence;
        for (int i = 0; i < seq.size(); i++) {
            SequenceItem item = seq.get(i);

            sb.append("    {\n");
            sb.append("      \"id\": \"").append(item.getId()).append("\",\n");

            sb.append("      \"angles\": [");
            List<String> angs = item.getAngles();
            for (int j = 0; j < angs.size(); j++) {
                sb.append("\"").append(angs.get(j)).append("\"");
                if (j + 1 < angs.size()) {
                    sb.append(", ");
                }
            }
            sb.append("]\n");

            sb.append("    }");
            if (i + 1 < seq.size()) {
                sb.append(",");
            }
            sb.append("\n");
        }

        sb.append("  ]\n");
        sb.append("}");

        return sb.toString();
    }
}

/**
 * Lightweight JSON parser supporting objects, arrays, strings,
 * numbers, booleans, and null. Output types include Map, List,
 * String, Number, Boolean, and null.
 */
@SuppressWarnings("unchecked")
class JsonParser {

    private final String json;
    private int index = 0;

    /**
     * Exception type used for reporting JSON parsing errors.
     */
    static class JsonParseException extends RuntimeException {
        public JsonParseException(String msg) {
            super(msg);
        }
    }

    /**
     * Create a parser for the given JSON string.
     * Throws JsonParseException for empty input.
     */
    public JsonParser(String json) {
        this.json = json.trim();
        if (this.json.isEmpty()) {
            throw new JsonParseException("Empty JSON string");
        }
    }

    /**
     * Skip whitespace characters until a non-whitespace character is reached.
     * Does not consume any non-whitespace characters.
     */
    private void skipWhitespace() {
        while (index < json.length() && Character.isWhitespace(json.charAt(index))) {
            index++;
        }
    }

    /**
     * Return the current character without advancing the index.
     * Throws JsonParseException if the end of input is reached.
     */
    private char peek() {
        if (index >= json.length()) {
            throw new JsonParseException("Unexpected end of JSON at position " + index);
        }
        return json.charAt(index);
    }

    /**
     * Consume and return the current character, advancing the index by one.
     * Throws JsonParseException if attempting to consume past end of input.
     */

    private char consume() {
        if (index >= json.length()) {
            throw new JsonParseException("Unexpected end of JSON at position " + index);
        }
        return json.charAt(index++);
    }

    /**
     * Consume the next character and verify it matches the expected one.
     * Throws JsonParseException if a different character is encountered.
     */
    private void consume(char expected) {
        char c = consume();
        if (c != expected) {
            throw new JsonParseException(
                    "Expected '" + expected + "' but found '" + c + "' at position " + (index - 1));
        }
    }

    /**
     * Parse the entire JSON input and return the resulting value.
     * After parsing, ensures that only trailing whitespace is allowed
     * and no additional non-whitespace characters remain.
     */
    public Object parse() {
        skipWhitespace();
        Object result = parseValue();
        skipWhitespace();
        if (index != json.length()) {
            throw new JsonParseException("Extra characters after JSON at position " + index);
        }
        return result;
    }

    /**
     * Parse a general JSON value by dispatching to the appropriate
     * parsing method based on the leading character.
     */
    private Object parseValue() {
        skipWhitespace();
        char c = peek();

        if (c == '{')
            return parseObject();
        if (c == '[')
            return parseArray();
        if (c == '"')
            return parseString();
        if (c == 't' || c == 'f')
            return parseBoolean();
        if (c == 'n')
            return parseNull();
        if (c == '-' || Character.isDigit(c))
            return parseNumber();

        throw new JsonParseException("Unexpected value '" + c + "' at position " + index);
    }

    /**
     * Parse a JSON object ("{...}") into a LinkedHashMap.
     * Preserves key insertion order to match the input JSON structure.
     */
    private Map<String, Object> parseObject() {
        Map<String, Object> map = new LinkedHashMap<>();
        consume('{');
        skipWhitespace();

        if (peek() == '}') {
            consume('}');
            return map;
        }

        while (true) {
            String key = parseString();
            skipWhitespace();
            consume(':');
            Object value = parseValue();
            map.put(key, value);

            skipWhitespace();
            char c = peek();
            if (c == ',') {
                consume(',');
                skipWhitespace();
            } else if (c == '}') {
                consume('}');
                break;
            } else {
                throw new JsonParseException("Expected ',' or '}' at position " + index);
            }
        }
        return map;
    }

    /**
     * Parse a JSON array ("[...]") into a List<Object>.
     * Elements are parsed recursively using parseValue().
     */
    private List<Object> parseArray() {
        List<Object> list = new ArrayList<>();
        consume('[');
        skipWhitespace();

        if (peek() == ']') {
            consume(']');
            return list;
        }

        while (true) {
            list.add(parseValue());
            skipWhitespace();

            char c = peek();
            if (c == ',') {
                consume(',');
                skipWhitespace();
            } else if (c == ']') {
                consume(']');
                break;
            } else {
                throw new JsonParseException("Expected ',' or ']' at position " + index);
            }
        }
        return list;
    }

    /**
     * Parse a JSON string, handling escape sequences such as
     * \" \\ \n \t and Unicode escapes of the form \\uXXXX.
     */
    private String parseString() {
        consume('"');
        StringBuilder sb = new StringBuilder();

        while (peek() != '"') {
            char c = consume();

            if (c == '\\') {
                char esc = consume();
                switch (esc) {
                    case '"':
                        sb.append('"');
                        break;
                    case '\\':
                        sb.append('\\');
                        break;
                    case '/':
                        sb.append('/');
                        break;
                    case 'b':
                        sb.append('\b');
                        break;
                    case 'f':
                        sb.append('\f');
                        break;
                    case 'n':
                        sb.append('\n');
                        break;
                    case 'r':
                        sb.append('\r');
                        break;
                    case 't':
                        sb.append('\t');
                        break;
                    case 'u':
                        if (index + 4 > json.length()) {
                            throw new JsonParseException("Incomplete Unicode escape at position " + index);
                        }
                        String hex = json.substring(index, index + 4);
                        try {
                            sb.append((char) Integer.parseInt(hex, 16));
                        } catch (NumberFormatException e) {
                            throw new JsonParseException("Invalid Unicode escape: \\u" + hex);
                        }
                        index += 4;
                        break;
                    default:
                        throw new JsonParseException("Invalid escape sequence: \\" + esc);
                }
            } else {
                sb.append(c);
            }
        }

        consume('"');
        return sb.toString();
    }

    /**
     * Parse a JSON number and return Integer, Long, or Double depending
     * on the value's format:
     * - No decimal/exponent → Long or Integer if in int range
     * - Otherwise → Double
     */
    private Number parseNumber() {
        StringBuilder sb = new StringBuilder();

        while (index < json.length() && "0123456789-.eE".indexOf(peek()) >= 0) {
            sb.append(consume());
        }

        String numStr = sb.toString();

        try {
            if (!numStr.contains(".") && !numStr.contains("e") && !numStr.contains("E")) {
                long longVal = Long.parseLong(numStr);
                if (longVal <= Integer.MAX_VALUE && longVal >= Integer.MIN_VALUE) {
                    return (int) longVal;
                }
                return longVal;
            }
            return Double.parseDouble(numStr);
        } catch (NumberFormatException e) {
            throw new JsonParseException("Invalid number format: " + numStr);
        }
    }

    /** Parse true/false. */
    private Boolean parseBoolean() {
        if (json.startsWith("true", index)) {
            index += 4;
            return true;
        }
        if (json.startsWith("false", index)) {
            index += 5;
            return false;
        }
        throw new JsonParseException("Invalid boolean at position " + index);
    }

    /** Parse null literal. */
    private Object parseNull() {
        if (json.startsWith("null", index)) {
            index += 4;
            return null;
        }
        throw new JsonParseException("Invalid null at position " + index);
    }

    /**
     * Retrieve a child value as a Map<String, Object>.
     * Throws JsonParseException if the key is missing or the value is not a map.
     */
    public static Map<String, Object> getMap(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null || !(v instanceof Map)) {
            throw new JsonParseException("Key '" + key + "' is missing or not a map");
        }
        return (Map<String, Object>) v;
    }

    /** Retrieve a List value by key or throw error. */
    public static List<Object> getList(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null || !(v instanceof List)) {
            throw new JsonParseException("Key '" + key + "' is missing or not a list");
        }
        return (List<Object>) v;
    }

    /** Retrieve a numeric value as double. */
    public static double getDouble(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (!(v instanceof Number))
            throw new JsonParseException("Key '" + key + "' is not a number");
        return ((Number) v).doubleValue();
    }

    /** Retrieve a numeric value as int. */
    public static int getInt(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (!(v instanceof Number))
            throw new JsonParseException("Key '" + key + "' is not an integer");
        return ((Number) v).intValue();
    }

    /** Retrieve a string value. */
    public static String getString(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (!(v instanceof String))
            throw new JsonParseException("Key '" + key + "' is not a string");
        return (String) v;
    }

    /** Retrieve a boolean value. */
    public static boolean getBoolean(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (!(v instanceof Boolean))
            throw new JsonParseException("Key '" + key + "' is not a boolean");
        return (Boolean) v;
    }
}

/**
 * Represents a pair consisting of a viewpoint identifier and a direction identifier.
 * This pair is used to describe coverage requirements or visibility relations
 * between viewpoints and viewing directions in the optimization task.
 *
 * The class is immutable, comparable, and provides well-defined equality and
 * hashing behavior, making it suitable for use in sorted collections,
 * hash-based containers, and as keys in maps.
 */
class DirectionPair implements Comparable<DirectionPair> {

    /** Identifier of the viewpoint from which the direction is observed. */
    private final String viewpointId;

    /** Identifier of the direction associated with the viewpoint. */
    private final String directionId;

    /**
     * Constructs a new DirectionPair with the specified viewpoint and direction.
     *
     * @param viewpointId non-null, non-empty identifier of the viewpoint
     * @param directionId non-null, non-empty identifier of the direction
     * @throws IllegalArgumentException if either identifier is null or empty
     */
    public DirectionPair(String viewpointId, String directionId) {
        if (viewpointId == null || viewpointId.isEmpty())
            throw new IllegalArgumentException("viewpointId cannot be null or empty");
        if (directionId == null || directionId.isEmpty())
            throw new IllegalArgumentException("directionId cannot be null or empty");

        this.viewpointId = viewpointId;
        this.directionId = directionId;
    }

    /**
     * Returns the identifier of the viewpoint.
     *
     * @return viewpoint identifier string
     */
    public String getViewpointId() {
        return viewpointId;
    }

    /**
     * Returns the identifier of the direction.
     *
     * @return direction identifier string
     */
    public String getDirectionId() {
        return directionId;
    }

    /**
     * Defines the natural ordering of DirectionPair objects.
     * Ordering is lexicographical: first by viewpointId, then by directionId.
     *
     * @param other the DirectionPair to compare against
     * @return negative if this < other, positive if this > other, zero if equal
     */
    @Override
    public int compareTo(DirectionPair other) {
        int c = viewpointId.compareTo(other.viewpointId);
        // If viewpointId differs, use that comparison; otherwise compare directionId
        return c != 0 ? c : directionId.compareTo(other.directionId);
    }

    /**
     * Indicates whether this pair is equal to another object.
     * Two DirectionPairs are equal if both their viewpointId and directionId match.
     *
     * @param o the object to compare with
     * @return true if the objects represent the same pair; false otherwise
     */
    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (!(o instanceof DirectionPair))
            return false;
        DirectionPair dp = (DirectionPair) o;
        return viewpointId.equals(dp.viewpointId) &&
               directionId.equals(dp.directionId);
    }

    /**
     * Computes a hash code consistent with equals(), combining both identifiers.
     *
     * @return hash code of this DirectionPair
     */
    @Override
    public int hashCode() {
        return Objects.hash(viewpointId, directionId);
    }

    /**
     * Returns a human-readable string representation of the pair
     * in the format: "(viewpointId, directionId)".
     *
     * @return string representation of this DirectionPair
     */
    @Override
    public String toString() {
        return "(" + viewpointId + ", " + directionId + ")";
    }
}


/**
 * Represents a viewpoint in 3D space, optionally marked as mandatory,
 * and associated with direction-specific precision values.
 *
 * A viewpoint includes:
 * - A unique identifier
 * - Its 3D coordinates (x, y, z)
 * - A mandatory flag
 * - A mapping from direction IDs to precision scores
 *
 * The precision map is stored as an unmodifiable copy to preserve immutability.
 */
class Viewpoint {

    /** Unique identifier of the viewpoint. */
    private final String id;

    /** X-coordinate in 3D space. */
    private final double x;

    /** Y-coordinate in 3D space. */
    private final double y;

    /** Z-coordinate in 3D space. */
    private final double z;

    /** Indicates whether this viewpoint must be included in the solution. */
    private final boolean mandatory;

    /** Mapping from direction identifier to precision score. */
    private final Map<String, Double> precisionByDir;

    /**
     * Creates a new immutable viewpoint with the specified attributes.
     *
     * @param id unique identifier of the viewpoint
     * @param x x-coordinate in 3D space
     * @param y y-coordinate in 3D space
     * @param z z-coordinate in 3D space
     * @param mandatory true if the viewpoint must be included in the solution
     * @param precisionMap map of direction IDs to precision values; may be null
     */
    public Viewpoint(String id, double x, double y, double z,
            boolean mandatory, Map<String, Double> precisionMap) {

        this.id = id;
        this.x = x;
        this.y = y;
        this.z = z;
        this.mandatory = mandatory;

        // Create an unmodifiable defensive copy of the precision map
        this.precisionByDir = precisionMap != null
                ? Collections.unmodifiableMap(new HashMap<>(precisionMap))
                : Collections.emptyMap();
    }

    /** Returns the unique identifier of the viewpoint. */
    public String getId() {
        return id;
    }

    /** Returns whether the viewpoint is mandatory. */
    public boolean isMandatory() {
        return mandatory;
    }

    /** Returns the x-coordinate in 3D space. */
    public double getX() {
        return x;
    }

    /** Returns the y-coordinate in 3D space. */
    public double getY() {
        return y;
    }

    /** Returns the z-coordinate in 3D space. */
    public double getZ() {
        return z;
    }

    /** Returns the map of direction identifiers to precision values. */
    public Map<String, Double> getPrecisionMap() {
        return precisionByDir;
    }

    /**
     * Returns the precision score for the specified direction.
     *
     * @param directionId direction identifier
     * @return precision value or null if no value exists
     */
    public Double getPrecision(String directionId) {
        return precisionByDir.get(directionId);
    }

    /**
     * Returns the precision score for the specified direction.
     * Returns 0.0 if the direction does not exist in the map.
     *
     * @param directionId direction identifier
     * @return precision value, or 0.0 if not present
     */
    public double getPrecisionSafe(String directionId) {
        Double v = precisionByDir.get(directionId);
        return v == null ? 0.0 : v;
    }

    /**
     * Computes the Euclidean distance from this viewpoint to another.
     *
     * @param other the viewpoint to measure distance to
     * @return Euclidean distance between the two viewpoints
     */
    public double distanceTo(Viewpoint other) {
        double dx = x - other.x;
        double dy = y - other.y;
        double dz = z - other.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }
}


/**
 * Represents a sample point in 3D space and the set of viewpoint-direction
 * pairs that can observe or cover this point.
 *
 * A sample point contains:
 * - A unique identifier
 * - 3D coordinates (x, y, z)
 * - A sorted, immutable list of DirectionPair objects representing coverage
 *
 * The list of covering pairs is stored as an unmodifiable sorted list to ensure
 * consistent ordering and immutability.
 */
class SamplePoint {

    /** Unique identifier of the sample point. */
    private final String id;

    /** X-coordinate in 3D space. */
    private final double x;

    /** Y-coordinate in 3D space. */
    private final double y;

    /** Z-coordinate in 3D space. */
    private final double z;

    /** Sorted and immutable list of viewpoint-direction pairs that cover this point. */
    private final List<DirectionPair> coveringPairs;

    /**
     * Constructs a new SamplePoint with the specified coordinates and coverage list.
     *
     * @param id unique identifier of the sample point
     * @param x x-coordinate in 3D space
     * @param y y-coordinate in 3D space
     * @param z z-coordinate in 3D space
     * @param pairs list of DirectionPair objects that cover this point; may be null
     */
    public SamplePoint(String id, double x, double y, double z,
            List<DirectionPair> pairs) {

        this.id = id;
        this.x = x;
        this.y = y;
        this.z = z;

        // Create a sorted, unmodifiable copy of the coverage list
        List<DirectionPair> sorted = new ArrayList<>(pairs != null ? pairs : Collections.emptyList());
        Collections.sort(sorted);
        this.coveringPairs = Collections.unmodifiableList(sorted);
    }

    /** Returns the unique identifier of the sample point. */
    public String getId() {
        return id;
    }

    /** Returns the x-coordinate of the sample point. */
    public double getX() {
        return x;
    }

    /** Returns the y-coordinate of the sample point. */
    public double getY() {
        return y;
    }

    /** Returns the z-coordinate of the sample point. */
    public double getZ() {
        return z;
    }

    /**
     * Returns the list of viewpoint-direction pairs that cover this point.
     * The returned list is sorted and immutable.
     *
     * @return list of covering DirectionPair objects
     */
    public List<DirectionPair> getCoveringPairs() {
        return coveringPairs;
    }
}


/**
 * Represents a symmetric connectivity or collision matrix for viewpoints.
 *
 * The matrix is square and stores integer values indicating whether two
 * viewpoints are connected, compatible, or collision-free depending on
 * the interpretation used by the algorithm. Symmetry is enforced when
 * setting values so that matrix[i][j] always equals matrix[j][i].
 */
class CollisionMatrix {

    /** Square symmetric matrix storing connectivity or collision values. */
    private final int[][] matrix;

    /**
     * Creates a new symmetric matrix of size n x n.
     *
     * @param n number of viewpoints represented in the matrix
     */
    public CollisionMatrix(int n) {
        matrix = new int[n][n];
    }

    /**
     * Sets the value for both (i, j) and (j, i), preserving symmetry.
     *
     * @param i first index
     * @param j second index
     * @param val value to assign
     */
    public void set(int i, int j, int val) {
        matrix[i][j] = val;
        matrix[j][i] = val;
    }

    /**
     * Returns whether the entries at (i, j) indicate connectivity.
     * A value of 1 is treated as "connected".
     *
     * @param i first index
     * @param j second index
     * @return true if the entry equals 1, false otherwise
     */
    public boolean isConnected(int i, int j) {
        return matrix[i][j] == 1;
    }

    /**
     * Retrieves the raw integer value stored at (i, j).
     *
     * @param i first index
     * @param j second index
     * @return the stored value
     */
    public int get(int i, int j) {
        return matrix[i][j];
    }

    /**
     * Returns the dimension of the square matrix.
     *
     * @return size of the matrix (number of viewpoints)
     */
    public int size() {
        return matrix.length;
    }
}


/**
 * Represents a fully parsed problem instance containing:
 * - A list of viewpoints
 * - A list of sample points
 * - A symmetric collision or connectivity matrix
 * - The starting viewpoint identifier
 * - A global weight parameter
 * - A precomputed all-pairs distance matrix
 *
 * The instance aggregates all static input data required by the
 * optimization algorithm. Most data structures are built once at
 * construction time and then treated as immutable.
 */
class Instance {

    /** Large fallback value used when distance computation yields invalid results. */
    private static final double BIG_DISTANCE = 1e12;

    /** Ordered list of all viewpoints in the instance. */
    private final List<Viewpoint> viewpoints;

    /** List of all sample points used for coverage evaluation. */
    private final List<SamplePoint> samplePoints;

    /** Symmetric matrix representing collisions or connectivity between viewpoints. */
    private final CollisionMatrix collisionMatrix;

    /** Weight parameter used by the optimization objective. */
    private final double weight;

    /** Identifier of the viewpoint where the route or solution starts. */
    private final String startViewpointId;

    /** Mapping from viewpoint ID to its index in the viewpoints list. */
    private final Map<String, Integer> viewpointIndex;

    /** Precomputed pairwise distance matrix between viewpoints. */
    private final double[][] distanceMatrix;

    /**
     * Constructs a new problem instance with all required components.
     *
     * @param viewpoints list of all viewpoints
     * @param samplePoints list of sample points
     * @param matrix collision or connectivity matrix
     * @param startViewpointId identifier of the starting viewpoint
     * @param weight weight parameter applied in scoring
     */
    public Instance(List<Viewpoint> viewpoints,
            List<SamplePoint> samplePoints,
            CollisionMatrix matrix,
            String startViewpointId,
            double weight) {

        this.viewpoints = viewpoints;
        this.samplePoints = samplePoints;
        this.collisionMatrix = matrix;
        this.startViewpointId = startViewpointId;
        this.weight = weight;

        // Index viewpoints by their unique identifiers
        viewpointIndex = new HashMap<>();
        for (int i = 0; i < viewpoints.size(); i++) {
            viewpointIndex.put(viewpoints.get(i).getId(), i);
        }

        // Compute all-pairs distances once for efficient lookup
        this.distanceMatrix = computeDistanceMatrixSafe();
    }

    /** Returns the list of viewpoints. */
    public List<Viewpoint> getViewpoints() {
        return viewpoints;
    }

    /** Returns the list of sample points. */
    public List<SamplePoint> getSamplePoints() {
        return samplePoints;
    }

    /** Returns the collision or connectivity matrix. */
    public CollisionMatrix getCollisionMatrix() {
        return collisionMatrix;
    }

    /** Returns the identifier of the starting viewpoint. */
    public String getStartViewpointId() {
        return startViewpointId;
    }

    /** Returns the weight parameter for the objective function. */
    public double getWeight() {
        return weight;
    }

    /**
     * Returns the index of the viewpoint with the given identifier.
     * Returns -1 if the identifier does not exist.
     *
     * @param id viewpoint identifier
     * @return index in the viewpoints list, or -1 if not found
     */
    public int getViewpointIndex(String id) {
        return viewpointIndex.getOrDefault(id, -1);
    }

    /** Returns the precomputed distance matrix. */
    public double[][] getDistanceMatrix() {
        return distanceMatrix;
    }

    /**
     * Computes the Euclidean distance between all pairs of viewpoints.
     * Invalid results such as NaN or infinity are replaced with BIG_DISTANCE.
     *
     * The resulting matrix is symmetric with zero diagonal entries.
     *
     * @return the computed distance matrix
     */
    public double[][] computeDistanceMatrixSafe() {

        int n = viewpoints.size();
        double[][] dist = new double[n][n];

        for (int i = 0; i < n; i++) {
            Viewpoint a = viewpoints.get(i);
            for (int j = 0; j < n; j++) {

                if (i == j) {
                    dist[i][j] = 0.0;
                    continue;
                }

                // Compute Euclidean distance between viewpoint i and j
                Viewpoint b = viewpoints.get(j);
                double dx = a.getX() - b.getX();
                double dy = a.getY() - b.getY();
                double dz = a.getZ() - b.getZ();

                double d = Math.sqrt(dx * dx + dy * dy + dz * dz);

                // Replace invalid distance values with a large fallback constant
                if (Double.isNaN(d) || Double.isInfinite(d)) {
                    d = BIG_DISTANCE;
                }

                dist[i][j] = d;
            }
        }

        return dist;
    }
}


/**
 * Builds an Instance object from raw parsed JSON data.
 *
 * This builder handles all structural validation, conversion of nested
 * JSON objects into typed model classes, interpretation of metadata fields,
 * normalization of coordinate formats, and safe numeric parsing.
 *
 * The resulting Instance is fully constructed with viewpoints, sample points,
 * collision matrix, weight parameter, starting viewpoint, and distance matrix.
 */
@SuppressWarnings("unchecked")
class InstanceBuilder {

    /** Raw parsed JSON tree representing the entire problem definition. */
    private final Map<String, Object> raw;

    /**
     * Creates a new builder using the provided JSON data map.
     *
     * @param raw top-level parsed JSON object
     */
    public InstanceBuilder(Map<String, Object> raw) {
        this.raw = Objects.requireNonNull(raw, "Raw data cannot be null");
    }

    /**
     * Converts the raw JSON structure into a complete problem instance.
     *
     * @return fully constructed Instance
     */
    public Instance build() {

        List<Viewpoint> viewpoints = parseViewpoints();
        List<SamplePoint> samplePoints = parseSamplePoints();
        CollisionMatrix matrix = parseCollisionMatrix(viewpoints.size());
        String start = determineStartViewpoint(viewpoints);
        double weight = parseWeight();

        return new Instance(viewpoints, samplePoints, matrix, start, weight);
    }

    /**
     * Parses the global weight parameter from metadata.
     * Falls back to default if missing or invalid.
     *
     * @return weight value
     */
    private double parseWeight() {
        Map<String, Object> meta = map(raw.get("metadata"));
        if (meta == null)
            return 100.0;
        if (meta.containsKey("weight"))
            return number(meta.get("weight"), 100.0);
        return number(meta.get("lambda"), 100.0);
    }

    /**
     * Parses the list of Viewpoint objects from the JSON input.
     *
     * @return list of viewpoint objects
     */
    private List<Viewpoint> parseViewpoints() {
        List<Object> vpRaw = list(raw.get("viewpoints"));
        if (vpRaw == null)
            throw new RuntimeException("Missing viewpoints");

        List<Viewpoint> result = new ArrayList<>();
        Set<String> ids = new HashSet<>();

        for (Object o : vpRaw) {
            Map<String, Object> vp = map(o);
            if (vp == null)
                continue;

            String id = string(vp.get("id"));
            if (id == null) {
                throw new RuntimeException("Viewpoint id is null");
            }
            if (!ids.add(id)) {
                throw new RuntimeException("Duplicate viewpoint ID: " + id);
            }

            boolean mandatory = bool(vp.get("is_mandatory"), false);
            double[] coords = parseCoords(vp);
            Map<String, Double> precisions = parsePrecision(vp);

            result.add(new Viewpoint(id, coords[0], coords[1], coords[2], mandatory, precisions));
        }

        return result;
    }

    /**
     * Parses the list of SamplePoint objects from the JSON input.
     *
     * @return list of sample points
     */
    private List<SamplePoint> parseSamplePoints() {
        List<Object> spRaw = list(raw.get("sample_points"));
        if (spRaw == null)
            return Collections.emptyList();

        List<SamplePoint> result = new ArrayList<>();

        for (Object o : spRaw) {
            Map<String, Object> sp = map(o);
            if (sp == null)
                continue;

            String id = string(sp.get("id"));
            double[] coords = parseCoords(sp);

            List<DirectionPair> pairs = new ArrayList<>();
            List<Object> pairRaw = list(sp.get("covering_pairs"));

            // Each covering pair is stored as a two-element array: [viewpointId, directionId]
            if (pairRaw != null) {
                for (Object p : pairRaw) {
                    List<Object> two = list(p);
                    if (two != null && two.size() >= 2) {
                        String vpId = string(two.get(0));
                        String dId = string(two.get(1));
                        if (vpId != null && dId != null) {
                            pairs.add(new DirectionPair(vpId, dId));
                        }
                    }
                }
            }

            result.add(new SamplePoint(id, coords[0], coords[1], coords[2], pairs));
        }

        return result;
    }

    /**
     * Parses a symmetric collision or connectivity matrix from JSON input.
     *
     * @param n expected dimension of the matrix based on number of viewpoints
     * @return constructed CollisionMatrix
     */
    private CollisionMatrix parseCollisionMatrix(int n) {
        List<Object> rows = list(raw.get("collision_matrix"));
        CollisionMatrix cm = new CollisionMatrix(n);
        if (rows == null)
            return cm;

        for (int i = 0; i < Math.min(n, rows.size()); i++) {
            List<Object> row = list(rows.get(i));
            if (row == null)
                continue;

            for (int j = 0; j < Math.min(n, row.size()); j++) {
                cm.set(i, j, integer(row.get(j), 0));
            }
        }
        return cm;
    }

    /**
     * Determines the starting viewpoint using metadata rules.
     * Priority order:
     * 1. Explicit metadata field "start_viewpoint"
     * 2. First mandatory viewpoint
     * 3. Fallback to the first viewpoint in the list
     *
     * @param vps list of viewpoints
     * @return identifier of starting viewpoint
     */
    private String determineStartViewpoint(List<Viewpoint> vps) {

        Map<String, Object> meta = map(raw.get("metadata"));
        if (meta != null) {
            String start = string(meta.get("start_viewpoint"));
            if (start != null && !start.isEmpty()) {
                return start;
            }
        }

        for (Viewpoint vp : vps) {
            if (vp.isMandatory()) {
                return vp.getId();
            }
        }

        return vps.isEmpty() ? "" : vps.get(0).getId();
    }

    /**
     * Parses 3D coordinates from either nested structure {coordinates: {x,y,z}}
     * or flat structure with top-level x, y, z fields.
     *
     * @param src source map containing coordinate values
     * @return array [x, y, z]
     */
    private double[] parseCoords(Map<String, Object> src) {
        Map<String, Object> pos = map(src.get("coordinates"));
        if (pos != null)
            return new double[] { number(pos.get("x"), 0), number(pos.get("y"), 0), number(pos.get("z"), 0) };

        return new double[] {
                number(src.get("x"), 0),
                number(src.get("y"), 0),
                number(src.get("z"), 0)
        };
    }

    /**
     * Parses a precision map from direction IDs to floating-point precision values.
     * Invalid or non-numeric entries default to 0.0.
     *
     * @param vp viewpoint JSON object
     * @return directional precision map
     */
    private Map<String, Double> parsePrecision(Map<String, Object> vp) {
        Map<String, Object> p = map(vp.get("precision"));
        Map<String, Double> result = new HashMap<>();
        if (p == null)
            return result;

        for (Map.Entry<String, Object> e : p.entrySet()) {
            Double v = numberObj(e.getValue());
            if (v == null)
                v = 0.0;
            result.put(e.getKey(), v);
        }
        return result;
    }

    // ---- Safe conversion helpers ----

    /**
     * Converts an object to a Map if possible.
     */
    private Map<String, Object> map(Object o) {
        return (o instanceof Map) ? (Map<String, Object>) o : null;
    }

    /**
     * Converts an object to a List if possible.
     */
    private List<Object> list(Object o) {
        return (o instanceof List) ? (List<Object>) o : null;
    }

    /**
     * Converts an object to a string, allowing null.
     */
    private String string(Object o) {
        return o == null ? null : o.toString();
    }

    /**
     * Converts an object to a boolean with a default fallback.
     */
    private boolean bool(Object o, boolean d) {
        return (o instanceof Boolean) ? (Boolean) o : d;
    }

    /**
     * Converts an object to a double with default fallback.
     */
    private double number(Object o, double d) {
        if (o instanceof Number)
            return ((Number) o).doubleValue();
        if (o instanceof String) {
            try {
                return Double.parseDouble((String) o);
            } catch (Exception ignore) {
            }
        }
        return d;
    }

    /**
     * Converts an object to a Double, returning null if invalid.
     */
    private Double numberObj(Object o) {
        if (o instanceof Number)
            return ((Number) o).doubleValue();
        if (o instanceof String) {
            try {
                return Double.parseDouble((String) o);
            } catch (Exception ignore) {
            }
        }
        return null;
    }

    /**
     * Converts an object to an integer with default fallback.
     */
    private int integer(Object o, int d) {
        if (o instanceof Number)
            return ((Number) o).intValue();
        if (o instanceof String) {
            try {
                return Integer.parseInt((String) o);
            } catch (Exception ignore) {
            }
        }
        return d;
    }
}


/**
 * Represents one step in the final visiting sequence.
 * A sequence item consists of a viewpoint identifier and the list of
 * viewing directions selected when visiting that viewpoint.
 *
 * The angles list is stored as an immutable defensive copy to preserve
 * immutability and ensure sequence items cannot be modified externally.
 */
class SequenceItem {

    /** Identifier of the viewpoint visited at this step. */
    private final String id;

    /** Immutable list of selected viewing direction identifiers. */
    private final List<String> angles;

    /**
     * Creates a new sequence item for the specified viewpoint and list of angles.
     *
     * @param id identifier of the viewpoint
     * @param angles list of selected direction labels; will be defensively copied
     */
    SequenceItem(String id, List<String> angles) {
        this.id = id;
        // Defensive copy to ensure immutability
        this.angles = Collections.unmodifiableList(new ArrayList<>(angles));
    }

    /** Returns the identifier of the viewpoint. */
    public String getId() {
        return id;
    }

    /** Returns the immutable list of selected viewing directions. */
    public List<String> getAngles() {
        return angles;
    }
}


/**
 * Container for the result produced by a greedy or hybrid optimization algorithm.
 * Stores the visiting sequence, total travel distance, raw precision score,
 * execution time, and the number of under-covered sample points.
 *
 * Instances of this class are immutable and intended to encapsulate a complete
 * snapshot of a solution for evaluation or output.
 */
class GreedySolution {

    /** Final ordered sequence of viewpoints with selected viewing directions. */
    final List<SequenceItem> sequence;

    /** Total travel distance of the computed route. */
    final double totalDistance;

    /** Raw precision sum, unscaled and possibly positive or negative. */
    final double totalPrecision;

    /** Execution time in milliseconds for generating this solution. */
    final long timeMs;

    /** Number of sample points whose coverage is below the required threshold. */
    final long uncovered;

    /**
     * Creates a new immutable greedy solution summary.
     *
     * @param seq ordered sequence of visited viewpoints and their chosen directions
     * @param dist total travel distance
     * @param prec total raw precision value
     * @param t execution time in milliseconds
     * @param uncov number of under-covered sample points
     */
    GreedySolution(List<SequenceItem> seq,
            double dist,
            double prec,
            long t,
            long uncov) {
        this.sequence = seq;
        this.totalDistance = dist;
        this.totalPrecision = prec;
        this.timeMs = t;
       	this.uncovered = uncov;
    }
}

/**
 * Greedy solver combining direction selection, coverage repair,
 * BFS-based routing, and collision-safe 2-opt improvement.
 *
 * Workflow:
 * 1) Work only on viewpoints connected to the start viewpoint.
 * 2) Greedily select positive-precision directions, balancing coverage gain and precision.
 * 3) For under-covered samples, first repair using positive precision, then fall back to negative precision.
 * 4) Build a feasible route over selected viewpoints using BFS and nearest neighbor heuristics,
 *    starting and ending at the start viewpoint.
 * 5) Apply 2-opt improvement steps without violating collision constraints.
 * 6) totalPrecision equals the sum of precision for all selected viewpoint–direction pairs,
 *    counted once per pair regardless of route repeats.
 */
class GreedySolver2Opt {

    /**
     * Maximum number of top-ranked candidates considered per iteration,
     * scaled by a constant factor to limit search breadth.
     */
    private final int topK;

    /** Weight of precision in the greedy scoring function. */
    private final double precisionWeight;

    /** Weight of coverage gain in the greedy scoring function. */
    private final double gainWeight;

    /**
     * Creates a solver with a specified topK and scoring weights.
     *
     * @param topK maximum candidate pool multiplier
     * @param precisionWeight scoring weight for direction precision
     * @param gainWeight scoring weight for coverage gain
     */
    GreedySolver2Opt(int topK, double precisionWeight, double gainWeight) {
        this.topK = Math.max(1, topK);
        this.precisionWeight = precisionWeight;
        this.gainWeight = gainWeight;
    }

    /**
     * Creates a solver with default scoring weights.
     *
     * @param topK number of candidate groups to consider per iteration
     */
    GreedySolver2Opt(int topK) {
        this(topK, 3.0, 5.0);
    }

    /**
     * Creates a solver with default topK and scoring parameters.
     */
    GreedySolver2Opt() {
        this(2, 3.0, 5.0);
    }

    /**
     * Internal candidate used during greedy selection.
     * Each candidate contains a viewpoint ID, direction ID, precision score,
     * and the list of sample IDs covered by this direction.
     */
    private static class DirectionCandidate {
        final String vpId;
        final String dirId;
        final double precision;
        final List<String> coveredSamples;

        DirectionCandidate(String v, String d, double p, List<String> c) {
            this.vpId = v;
            this.dirId = d;
            this.precision = p;
            this.coveredSamples = c;
        }
    }

    /**
     * Result wrapper for a constructed route consisting of viewpoint indices.
     */
    private static class RouteResult {
        final List<Integer> route;

        RouteResult(List<Integer> r) {
            this.route = r;
        }
    }

    /**
     * Computes a greedy solution for the given instance.
     * The process includes:
     * - Selecting a set of directions through a greedy heuristic
     * - Repairing coverage for samples below required thresholds
     * - Constructing a feasible route via BFS and nearest neighbor methods
     * - Applying collision-safe 2-opt optimization
     *
     * @param ins problem instance containing viewpoints, sample points, and collision matrix
     * @return a fully computed GreedySolution
     */
    GreedySolution solve(Instance ins) {

        long t0 = System.currentTimeMillis();

        List<Viewpoint> vps = ins.getViewpoints();
        List<SamplePoint> sps = ins.getSamplePoints();
        CollisionMatrix cm = ins.getCollisionMatrix();

        if (vps.isEmpty()) {
            return new GreedySolution(Collections.<SequenceItem>emptyList(),
                    0.0, 0.0, 0L, sps.size());
        }

        // Determine start viewpoint index, with fallback if missing
        String startId = ins.getStartViewpointId();
        int startIdx = ins.getViewpointIndex(startId);
        if (startIdx < 0)
            startIdx = 0;

        // Identify connected component reachable from the start viewpoint
        BitSet reachable = connectedComponentFromStart(cm, startIdx, vps.size());

        // Map each direction pair to its covered sample IDs
        Map<DirectionPair, List<String>> pairToSamples = buildPairCoverageIndex(sps);

        // Maintain coverage count and selected direction mapping
        Map<String, Integer> coverage = new HashMap<String, Integer>();
        Map<String, List<String>> selectedDirs = new HashMap<String, List<String>>();
        Set<DirectionPair> chosen = new HashSet<DirectionPair>();

        // Create list of positive-precision candidates
        List<DirectionCandidate> positiveCands = buildPositiveCandidates(vps, reachable, pairToSamples);

        // Phase 1: Greedy selection using positive precision
        greedySelection(sps, coverage, selectedDirs, chosen, positiveCands, pairToSamples);

        // Phase 2: Coverage repair if any samples remain under-covered
        repairCoverage(ins, vps, sps, coverage, selectedDirs, chosen, pairToSamples, reachable);

        // Count number of insufficiently covered samples
        long uncovered = countUncovered(sps, coverage, 3);

        // Collect all viewpoints that must be visited
        Set<Integer> requiredIdxSet = new HashSet<Integer>();
        requiredIdxSet.add(startIdx);
        for (Map.Entry<String, List<String>> e : selectedDirs.entrySet()) {
            String vid = e.getKey();
            int idx = ins.getViewpointIndex(vid);
            if (idx >= 0 && reachable.get(idx)) {
                requiredIdxSet.add(idx);
            }
        }
        if (requiredIdxSet.isEmpty()) {
            requiredIdxSet.add(startIdx);
        }

        List<Integer> requiredIdx = new ArrayList<Integer>(requiredIdxSet);
        Collections.sort(requiredIdx);

        // Build initial route using BFS and nearest neighbor logic
        double[][] dist = ins.getDistanceMatrix();
        RouteResult rr = buildLegalRouteWithBFS(requiredIdx, startIdx, dist, cm);
        List<Integer> route = rr.route;

        // Refine route using collision-safe 2-opt
        route = twoOptSafe(route, dist, cm);

        // Compute route length
        double totalDist = routeDistance(route, dist);

        // Compute sum of precision for selected directions
        double totalPrec = computeTotalPrecision(selectedDirs, ins);

        long t1 = System.currentTimeMillis();

        // Build final visiting sequence
        List<SequenceItem> seq = new ArrayList<SequenceItem>();
        for (int i = 0; i < route.size(); i++) {
            int idx = route.get(i);
            Viewpoint vp = vps.get(idx);
            String vid = vp.getId();
            List<String> dirs = selectedDirs.get(vid);
            if (dirs == null)
                dirs = Collections.emptyList();
            seq.add(new SequenceItem(vid, dirs));
        }

        return new GreedySolution(seq, totalDist, totalPrec, (t1 - t0), uncovered);
    }

    /**
     * Builds all positive-precision direction candidates that are reachable.
     * A candidate is included only if it covers at least one sample point.
     */
    private static List<DirectionCandidate> buildPositiveCandidates(
            List<Viewpoint> vps,
            BitSet reachable,
            Map<DirectionPair, List<String>> pairToSamples) {

        List<DirectionCandidate> cands = new ArrayList<DirectionCandidate>();

        for (int i = 0; i < vps.size(); i++) {
            if (!reachable.get(i))
                continue;
            Viewpoint vp = vps.get(i);
            Map<String, Double> pmap = vp.getPrecisionMap();
            if (pmap == null || pmap.isEmpty())
                continue;

            for (Map.Entry<String, Double> e : pmap.entrySet()) {
                String dirId = e.getKey();
                double p = safeVal(e.getValue());
                if (p <= 0.0)
                    continue;

                DirectionPair dp = new DirectionPair(vp.getId(), dirId);
                List<String> covered = pairToSamples.get(dp);
                if (covered == null || covered.isEmpty())
                    continue;

                cands.add(new DirectionCandidate(vp.getId(), dirId, p, covered));
            }
        }

        // Sort candidates by descending precision
        Collections.sort(cands, new Comparator<DirectionCandidate>() {
            public int compare(DirectionCandidate a, DirectionCandidate b) {
                return Double.compare(b.precision, a.precision);
            }
        });

        return cands;
    }

    /**
     * Greedy selection of directions based on precision and coverage gain,
     * applied until either all samples reach required coverage or no
     * beneficial candidate remains.
     */
    private void greedySelection(
            List<SamplePoint> sps,
            Map<String, Integer> coverage,
            Map<String, List<String>> selectedDirs,
            Set<DirectionPair> chosen,
            List<DirectionCandidate> candidates,
            Map<DirectionPair, List<String>> pairToSamples) {

        while (!allSamplesCoveredAtLeast(coverage, sps, 3)) {

            DirectionCandidate best = null;
            double bestScore = -1e18;

            int limit = Math.min(topK * 50, candidates.size());
            for (int i = 0; i < limit; i++) {
                DirectionCandidate c = candidates.get(i);
                DirectionPair dp = new DirectionPair(c.vpId, c.dirId);
                if (chosen.contains(dp))
                    continue;

                // Compute coverage gain for this candidate
                int gain = 0;
                for (int j = 0; j < c.coveredSamples.size(); j++) {
                    String sid = c.coveredSamples.get(j);
                    if (coverage.getOrDefault(sid, 0) < 3)
                        gain++;
                }
                if (gain <= 0)
                    continue;

                // Score = weighted precision + weighted coverage gain
                double score = precisionWeight * c.precision + gainWeight * gain;
                if (score > bestScore) {
                    bestScore = score;
                    best = c;
                }
            }

            if (best == null) {
                break;
            }

            // Accept chosen candidate
            DirectionPair chosenPair = new DirectionPair(best.vpId, best.dirId);
            chosen.add(chosenPair);
            List<String> dirs = selectedDirs.get(best.vpId);
            if (dirs == null) {
                dirs = new ArrayList<String>();
                selectedDirs.put(best.vpId, dirs);
            }
            dirs.add(best.dirId);

            // Update coverage counters
            List<String> covered = pairToSamples.get(chosenPair);
            if (covered != null) {
                for (int j = 0; j < covered.size(); j++) {
                    String sid = covered.get(j);
                    Integer cur = coverage.get(sid);
                    coverage.put(sid, (cur == null ? 1 : cur + 1));
                }
            }
        }
    }

    /**
     * Repairs coverage deficiencies for all samples by selecting
     * additional direction pairs. Positive-precision directions are
     * attempted first, followed by negative precision if necessary.
     */
    private void repairCoverage(
            Instance ins,
            List<Viewpoint> vps,
            List<SamplePoint> sps,
            Map<String, Integer> coverage,
            Map<String, List<String>> selectedDirs,
            Set<DirectionPair> chosen,
            Map<DirectionPair, List<String>> pairToSamples,
            BitSet reachable) {

        for (int si = 0; si < sps.size(); si++) {
            SamplePoint sp = sps.get(si);
            String sid = sp.getId();
            int current = coverage.getOrDefault(sid, 0);
            int need = 3 - current;
            if (need <= 0)
                continue;

            List<DirectionPair> pos = new ArrayList<DirectionPair>();
            List<DirectionPair> neg = new ArrayList<DirectionPair>();

            // Separate covering pairs into positive and negative precision lists
            List<DirectionPair> cps = sp.getCoveringPairs();
            for (int i = 0; i < cps.size(); i++) {
                DirectionPair dp = cps.get(i);
                if (chosen.contains(dp))
                    continue;

                int vidx = ins.getViewpointIndex(dp.getViewpointId());
                if (vidx < 0 || !reachable.get(vidx))
                    continue;

                double p = safeVal(vps.get(vidx).getPrecision(dp.getDirectionId()));
                if (p > 0)
                    pos.add(dp);
                else
                    neg.add(dp);
            }

            Comparator<DirectionPair> cmp = new Comparator<DirectionPair>() {
                public int compare(DirectionPair a, DirectionPair b) {
                    double pa = getPrecision(ins, vps, a);
                    double pb = getPrecision(ins, vps, b);
                    return Double.compare(pb, pa);
                }
            };
            Collections.sort(pos, cmp);
            Collections.sort(neg, cmp);

            // First try positive directions
            need = coverWithList(sid, need, pos,
                    chosen, selectedDirs, coverage, pairToSamples, ins);

            // Then negative directions if needed
            if (need > 0) {
                need = coverWithList(sid, need, neg,
                        chosen, selectedDirs, coverage, pairToSamples, ins);
            }
        }
    }

    /**
     * Attempts to cover a sample using a list of direction pairs.
     * Each accepted pair updates coverage and contributes to satisfying
     * the remaining coverage need. Returns the remaining needed amount.
     */
    private static int coverWithList(
            String targetSampleId,
            int need,
            List<DirectionPair> dps,
            Set<DirectionPair> chosen,
            Map<String, List<String>> selectedDirs,
            Map<String, Integer> coverage,
            Map<DirectionPair, List<String>> pairToSamples,
            Instance ins) {

        for (int i = 0; i < dps.size() && need > 0; i++) {
            DirectionPair dp = dps.get(i);
            if (chosen.contains(dp))
                continue;

            chosen.add(dp);

            List<String> dirs = selectedDirs.get(dp.getViewpointId());
            if (dirs == null) {
                dirs = new ArrayList<String>();
                selectedDirs.put(dp.getViewpointId(), dirs);
            }
            dirs.add(dp.getDirectionId());

            List<String> covered = pairToSamples.get(dp);
            if (covered != null) {
                for (int j = 0; j < covered.size(); j++) {
                    String sid = covered.get(j);
                    Integer cur = coverage.get(sid);
                    coverage.put(sid, (cur == null ? 1 : cur + 1));
                }
            }

            need = 3 - coverage.getOrDefault(targetSampleId, 0);
        }
        return need;
    }

    /**
     * Computes the connected component reachable from a start index,
     * using the collision matrix adjacency.
     */
    private static BitSet connectedComponentFromStart(
            CollisionMatrix cm, int startIdx, int n) {

        BitSet vis = new BitSet(n);
        Queue<Integer> q = new ArrayDeque<Integer>();
        vis.set(startIdx);
        q.add(startIdx);

        while (!q.isEmpty()) {
            int u = q.poll();
            for (int v = 0; v < n; v++) {
                if (!vis.get(v) && cm.isConnected(u, v)) {
                    vis.set(v);
                    q.add(v);
                }
            }
        }
        return vis;
    }

    /**
     * Builds a feasible route visiting all required viewpoint indices,
     * starting and ending at a given start index. Uses nearest-neighbor
     * on collision-permitted edges and BFS fallback when needed.
     */
    private static RouteResult buildLegalRouteWithBFS(
            List<Integer> requiredIdx,
            int startIdx,
            double[][] dist,
            CollisionMatrix cm) {

        List<Integer> route = new ArrayList<Integer>();
        Set<Integer> left = new HashSet<Integer>(requiredIdx);

        int curr = startIdx;
        route.add(curr);
        left.remove(curr);

        // Greedy nearest-neighbor traversal with BFS escapes
        while (!left.isEmpty()) {

            int next = -1;
            double best = Double.POSITIVE_INFINITY;

            for (int t : left) {
                if (cm.isConnected(curr, t) && dist[curr][t] < best) {
                    best = dist[curr][t];
                    next = t;
                }
            }

            if (next != -1) {
                route.add(next);
                left.remove(next);
                curr = next;
                continue;
            }

            List<Integer> path = bfsFindPathToAnyTarget(curr, left, cm);
            if (path.isEmpty())
                break;

            for (int i = 1; i < path.size(); i++) {
                int node = path.get(i);
                route.add(node);
                left.remove(node);
            }
            curr = route.get(route.size() - 1);
        }

        // Ensure return to start
        if (!route.isEmpty()) {
            int last = route.get(route.size() - 1);
            if (last != startIdx) {
                Set<Integer> onlyStart = new HashSet<Integer>();
                onlyStart.add(startIdx);
                List<Integer> back = bfsFindPathToAnyTarget(last, onlyStart, cm);
                if (!back.isEmpty()) {
                    for (int i = 1; i < back.size(); i++) {
                        route.add(back.get(i));
                    }
                } else {
                    route.add(startIdx);
                }
            }
        }

        return new RouteResult(route);
    }

    /**
     * BFS search for a path from a starting node to any node in a target set.
     * Returns the first valid path found.
     */
    private static List<Integer> bfsFindPathToAnyTarget(
            int start,
            Set<Integer> targets,
            CollisionMatrix cm) {

        int n = cm.size();
        Queue<Integer> q = new ArrayDeque<Integer>();
        boolean[] vis = new boolean[n];
        int[] pre = new int[n];
        Arrays.fill(pre, -1);

        q.add(start);
        vis[start] = true;

        while (!q.isEmpty()) {
            int u = q.poll();
            for (int v = 0; v < n; v++) {
                if (!vis[v] && cm.isConnected(u, v)) {
                    vis[v] = true;
                    pre[v] = u;
                    if (targets.contains(v)) {
                        List<Integer> path = new ArrayList<Integer>();
                        int x = v;
                        while (x != -1) {
                            path.add(x);
                            x = pre[x];
                        }
                        Collections.reverse(path);
                        return path;
                    }
                    q.add(v);
                }
            }
        }
        return Collections.emptyList();
    }

    /**
     * Performs collision-safe 2-opt optimization by replacing edges only
     * when new edges remain valid under the collision matrix.
     */
    private static List<Integer> twoOptSafe(
            List<Integer> route,
            double[][] dist,
            CollisionMatrix cm) {

        int n = route.size();
        if (n <= 4)
            return route;

        boolean improved = true;
        while (improved) {
            improved = false;
            for (int i = 1; i < n - 2; i++) {
                for (int j = i + 1; j < n - 1; j++) {

                    int a = route.get(i - 1);
                    int b = route.get(i);
                    int c = route.get(j);
                    int d = route.get(j + 1);

                    if (!cm.isConnected(a, c) || !cm.isConnected(b, d))
                        continue;

                    double oldCost = dist[a][b] + dist[c][d];
                    double newCost = dist[a][c] + dist[b][d];

                    if (newCost + 1e-9 < oldCost) {
                        reverseSegment(route, i, j);
                        improved = true;
                    }
                }
            }
        }
        return route;
    }

    /**
     * Reverses the subsegment route[i..j] in place.
     */
    private static void reverseSegment(List<Integer> route, int i, int j) {
        while (i < j) {
            int tmp = route.get(i);
            route.set(i, route.get(j));
            route.set(j, tmp);
            i++;
            j--;
        }
    }

    /**
     * Returns true if all samples have coverage at least k.
     */
    private static boolean allSamplesCoveredAtLeast(
            Map<String, Integer> cov,
            List<SamplePoint> samples,
            int k) {

        for (int i = 0; i < samples.size(); i++) {
            SamplePoint sp = samples.get(i);
            if (cov.getOrDefault(sp.getId(), 0) < k)
                return false;
        }
        return true;
    }

    /**
     * Counts how many samples have coverage strictly less than k.
     */
    private static long countUncovered(
            List<SamplePoint> sps,
            Map<String, Integer> coverage,
            int k) {

        long cnt = 0;
        for (int i = 0; i < sps.size(); i++) {
            SamplePoint sp = sps.get(i);
            if (coverage.getOrDefault(sp.getId(), 0) < k)
                cnt++;
        }
        return cnt;
    }

    /**
     * Computes the total length of a route by summing distances of consecutive edges.
     */
    private static double routeDistance(List<Integer> route, double[][] dist) {
        double sum = 0.0;
        for (int i = 0; i + 1 < route.size(); i++) {
            int a = route.get(i);
            int b = route.get(i + 1);
            sum += dist[a][b];
        }
        return sum;
    }

    /**
     * Computes total precision over all selected viewpoint–direction pairs.
     * Each pair contributes once, regardless of how many times its viewpoint
     * appears in the final route.
     */
    private static double computeTotalPrecision(
            Map<String, List<String>> selectedDirs,
            Instance ins) {

        double s = 0.0;
        List<Viewpoint> vps = ins.getViewpoints();

        for (Map.Entry<String, List<String>> e : selectedDirs.entrySet()) {
            String vid = e.getKey();
            int idx = ins.getViewpointIndex(vid);
            if (idx < 0 || idx >= vps.size())
                continue;

            Viewpoint vp = vps.get(idx);
            List<String> dirs = e.getValue();
            for (int i = 0; i < dirs.size(); i++) {
                String d = dirs.get(i);
                s += vp.getPrecisionSafe(d);
            }
        }
        return s;
    }

    /**
     * Safely converts a precision value into a usable double.
     * Null, NaN, or infinite values are treated as zero.
     */
    private static double safeVal(Double v) {
        if (v == null)
            return 0.0;
        if (Double.isNaN(v) || Double.isInfinite(v))
            return 0.0;
        return v.doubleValue();
    }

    /**
     * Builds a mapping from each viewpoint–direction pair to
     * the list of sample IDs it covers.
     */
    private static Map<DirectionPair, List<String>> buildPairCoverageIndex(
            List<SamplePoint> sps) {

        Map<DirectionPair, List<String>> map = new HashMap<DirectionPair, List<String>>();
        for (int i = 0; i < sps.size(); i++) {
            SamplePoint sp = sps.get(i);
            String sid = sp.getId();
            List<DirectionPair> cps = sp.getCoveringPairs();
            for (int j = 0; j < cps.size(); j++) {
                DirectionPair dp = cps.get(j);
                List<String> lst = map.get(dp);
                if (lst == null) {
                    lst = new ArrayList<String>();
                    map.put(dp, lst);
                }
                lst.add(sid);
            }
        }
        return map;
    }

    /**
     * Retrieves precision for sorting direction pairs by descending precision.
     */
    private static double getPrecision(
            Instance ins,
            List<Viewpoint> vps,
            DirectionPair dp) {

        int vidx = ins.getViewpointIndex(dp.getViewpointId());
        if (vidx < 0 || vidx >= vps.size())
            return Double.NEGATIVE_INFINITY;
        Double p = vps.get(vidx).getPrecision(dp.getDirectionId());
        return safeVal(p);
    }
}


/**
 * Represents a negative-precision direction associated with a viewpoint.
 *
 * This structure is used during the cleanup stage of HybridGreedy2OptGAInspired
 * to evaluate and potentially remove directions whose precision values are
 * negative but still provide useful coverage for certain sample points.
 *
 * Fields:
 * - vpId: identifier of the viewpoint that owns this direction
 * - dirId: direction identifier
 * - precision: negative precision value associated with this direction
 * - coveredSamples: list of sample point identifiers covered by this direction
 */
class NegDir {

    /** Identifier of the viewpoint this negative direction belongs to. */
    public final String vpId;

    /** Identifier of the viewing direction. */
    public final String dirId;

    /** Negative precision value for this viewpoint–direction pair. */
    public final double precision;

    /** Sample point identifiers covered by this direction. */
    public final List<String> coveredSamples;

    /**
     * Creates a new negative-direction record.
     *
     * @param vpId viewpoint identifier
     * @param dirId direction identifier
     * @param precision negative precision value
     * @param coveredSamples list of sample IDs covered by this direction
     */
    public NegDir(String vpId, String dirId, double precision, List<String> coveredSamples) {
        this.vpId = vpId;
        this.dirId = dirId;
        this.precision = precision;
        this.coveredSamples = coveredSamples;
    }
}

/**
 * HybridGreedy2OptGAInspired
 *
 * Performs a two-stage optimization based on GreedySolver2Opt results.
 *
 * Steps:
 * 1. Add all positive-precision directions for every already-selected viewpoint.
 * 2. Remove negative-precision directions whenever coverage of all samples
 *    remains at least 3.
 * 3. Construct a feasible visiting route using BFS-based expansion and
 *    nearest-neighbor heuristics, then apply collision-safe 2-opt refinement.
 * 4. Attempt viewpoint pruning: remove a viewpoint if overall coverage
 *    remains feasible and the objective improves.
 *
 * The objective is defined as:
 *   route distance − λ · total precision
 * where λ is given by the input instance.
 */
class HybridGreedy2OptGAInspired {

    /** Global random generator used by some stochastic aspects of refinement. */
    private static final Random rnd = new Random(20808220);

    /**
     * Main optimization entry point.
     *
     * Applies positive-direction filling, negative-direction cleanup,
     * route construction, 2-opt refinement, and viewpoint pruning until
     * no further improvement is detected or a guard limit is reached.
     *
     * @param ins problem instance containing viewpoints, samples, distances, etc.
     * @param greedySeed initial solution produced by GreedySolver2Opt
     * @return improved solution if possible; otherwise returns greedySeed
     */
    public GreedySolution solve(Instance ins, GreedySolution greedySeed) {

        long t0 = System.currentTimeMillis();

        List<Viewpoint> vps = ins.getViewpoints();
        if (vps.isEmpty())
            return greedySeed;

        int nVp = vps.size();
        int startIdx = ins.getViewpointIndex(ins.getStartViewpointId());
        if (startIdx < 0)
            startIdx = 0;

        double lambda = ins.getWeight();
        double[][] dist = ins.getDistanceMatrix();
        Map<DirectionPair, List<String>> pairToSamples = buildPairCoverageIndex(ins);

        // Extract initial selected directions from the greedy seed route
        Map<String, List<String>> selectedDirs = extractDirsFromGreedy(greedySeed);

        // Add all positive-precision directions for each viewpoint
        fillAllPositiveDirections(ins, selectedDirs);

        // Remove negative-precision directions while maintaining coverage >= 3
        cleanNegativeDirections(ins, selectedDirs, pairToSamples);

        // Build initial list of viewpoint indices to visit (including start)
        List<Integer> initVP = buildViewpointIndexList(ins, selectedDirs, startIdx);
        if (initVP.isEmpty())
            initVP.add(startIdx);

        // Construct feasible route using BFS + nearest-neighbor heuristic
        RouteResult routeRes = buildLegalRouteWithBFS(initVP, startIdx, dist, ins.getCollisionMatrix(), ins);
        if (routeRes.route.isEmpty())
            return greedySeed;

        // Apply safe 2-opt to refine route
        twoOptSafe(routeRes.route, dist, ins.getCollisionMatrix());

        double bestObj = computeObjective(ins, routeRes.route, selectedDirs, dist, lambda);
        List<Integer> route = routeRes.route;

        boolean improved = true;
        int guard = 0;

        // Viewpoint pruning loop
        while (improved && guard++ < nVp) {
            improved = false;

            LinkedHashSet<Integer> vpSet = new LinkedHashSet<>(route);

            for (Integer vpIdxObj : vpSet) {
                int vpIdx = vpIdxObj;
                if (vpIdx == startIdx || vpIdx < 0 || vpIdx >= nVp)
                    continue;

                String vid = vps.get(vpIdx).getId();
                if (!selectedDirs.containsKey(vid))
                    continue;

                // Check if removing this viewpoint keeps coverage feasible
                if (!canRemoveViewpoint(ins, vid, selectedDirs, pairToSamples))
                    continue;

                // Try candidate without this viewpoint
                Map<String, List<String>> candDirs = deepCopy(selectedDirs);
                candDirs.remove(vid);

                if (candDirs.isEmpty())
                    continue;

                List<Integer> candVP = buildViewpointIndexList(ins, candDirs, startIdx);
                if (!candVP.contains(startIdx))
                    candVP.add(startIdx);

                RouteResult candRes = buildLegalRouteWithBFS(candVP, startIdx, dist, ins.getCollisionMatrix(), ins);
                if (candRes.route.isEmpty())
                    continue;

                List<Integer> candRoute = new ArrayList<>(candRes.route);
                twoOptSafe(candRoute, dist, ins.getCollisionMatrix());

                double candObj = computeObjective(ins, candRoute, candDirs, dist, lambda);

                // Accept candidate if objective improves
                if (candObj + 1e-6 < bestObj) {
                    bestObj = candObj;
                    selectedDirs = candDirs;
                    route = candRoute;
                    improved = true;
                    break;
                }
            }
        }

        // Compute final statistics
        long uncovered = countUncovered(ins, selectedDirs, pairToSamples);
        double totalDist = routeDistance(route, dist);
        double totalPrec = precisionSum(ins, selectedDirs);

        // If hybrid causes uncovered samples while greedy seed had none, revert
        if (uncovered > 0 && greedySeed.uncovered == 0)
            return greedySeed;

        // Build final visiting sequence
        List<SequenceItem> seq = new ArrayList<>();
        for (int idx : route) {
            String vid = vps.get(idx).getId();
            List<String> dirs = selectedDirs.getOrDefault(vid, Collections.emptyList());
            seq.add(new SequenceItem(vid, dirs));
        }

        long t1 = System.currentTimeMillis();
        return new GreedySolution(seq, totalDist, totalPrec, (t1 - t0), uncovered);
    }


    /**
     * Extracts viewpoint-to-direction mapping from a GreedySolution.
     */
    private Map<String, List<String>> extractDirsFromGreedy(GreedySolution sol) {
        Map<String, List<String>> map = new HashMap<>();
        for (SequenceItem item : sol.sequence)
            map.put(item.getId(), new ArrayList<>(item.getAngles()));
        return map;
    }


    /**
     * For each viewpoint already selected, add all positive-precision directions
     * that were not yet included.
     */
    private void fillAllPositiveDirections(Instance ins, Map<String, List<String>> selectedDirs) {
        for (Viewpoint vp : ins.getViewpoints()) {
            String vid = vp.getId();
            if (!selectedDirs.containsKey(vid))
                continue;

            Map<String, Double> pmap = vp.getPrecisionMap();
            if (pmap == null)
                continue;

            List<String> dirs = selectedDirs.computeIfAbsent(vid, k -> new ArrayList<>());
            HashSet<String> set = new HashSet<>(dirs);

            for (var e : pmap.entrySet()) {
                if (e.getValue() != null && e.getValue() > 0 && !set.contains(e.getKey())) {
                    set.add(e.getKey());
                    dirs.add(e.getKey());
                }
            }
        }
    }


    /**
     * Removes negative-precision directions when doing so does not reduce
     * coverage of any sample below the required threshold of 3.
     */
    private void cleanNegativeDirections(
            Instance ins,
            Map<String, List<String>> selectedDirs,
            Map<DirectionPair, List<String>> pairToSamples) {

        Map<String, Integer> coverage = new HashMap<>();

        // Compute initial coverage
        for (var e : selectedDirs.entrySet()) {
            for (String d : e.getValue()) {
                List<String> ss = pairToSamples.get(new DirectionPair(e.getKey(), d));
                if (ss != null)
                    for (String sid : ss)
                        coverage.put(sid, coverage.getOrDefault(sid, 0) + 1);
            }
        }

        // Collect all negative directions
        List<NegDir> negList = new ArrayList<>();

        for (var e : selectedDirs.entrySet()) {
            String vid = e.getKey();
            int vpIdx = ins.getViewpointIndex(vid);
            if (vpIdx < 0)
                continue;

            Viewpoint vp = ins.getViewpoints().get(vpIdx);

            for (String d : e.getValue()) {
                Double p = vp.getPrecision(d);
                if (p != null && p < 0) {
                    DirectionPair dp = new DirectionPair(vid, d);
                    List<String> ss = pairToSamples.getOrDefault(dp, Collections.emptyList());
                    negList.add(new NegDir(vid, d, p, new ArrayList<>(ss)));
                }
            }
        }

        // Sort by most negative precision first
        negList.sort(Comparator.comparingDouble(a -> a.precision));

        // Attempt removing each negative direction
        for (NegDir nd : negList) {
            boolean canDrop = true;

            for (String sid : nd.coveredSamples) {
                if (coverage.getOrDefault(sid, 0) <= 3) {
                    canDrop = false;
                    break;
                }
            }

            if (!canDrop)
                continue;

            // Remove direction
            List<String> dirs = selectedDirs.get(nd.vpId);
            if (dirs != null) {
                dirs.remove(nd.dirId);
                if (dirs.isEmpty())
                    selectedDirs.remove(nd.vpId);
            }

            // Update coverage
            for (String sid : nd.coveredSamples)
                coverage.put(sid, coverage.get(sid) - 1);
        }
    }


    /**
     * Builds a list of viewpoint indices based on selected directions.
     * Ensures the starting viewpoint is included.
     */
    private List<Integer> buildViewpointIndexList(
            Instance ins,
            Map<String, List<String>> selectedDirs,
            int startIdx) {

        List<Integer> list = new ArrayList<>();
        HashSet<Integer> seen = new HashSet<>();

        list.add(startIdx);
        seen.add(startIdx);

        for (String vid : selectedDirs.keySet()) {
            int idx = ins.getViewpointIndex(vid);
            if (idx >= 0 && seen.add(idx))
                list.add(idx);
        }
        return list;
    }


    /**
     * Determines whether removing a viewpoint keeps all samples with coverage ≥ 3.
     */
    private boolean canRemoveViewpoint(
            Instance ins,
            String vid,
            Map<String, List<String>> selectedDirs,
            Map<DirectionPair, List<String>> pairToSamples) {

        if (!selectedDirs.containsKey(vid))
            return false;

        Map<String, Integer> cover = new HashMap<>();

        // Compute current coverage
        for (var e : selectedDirs.entrySet()) {
            for (String d : e.getValue()) {
                List<String> ss = pairToSamples.get(new DirectionPair(e.getKey(), d));
                if (ss != null)
                    for (String sid : ss)
                        cover.put(sid, cover.getOrDefault(sid, 0) + 1);
            }
        }

        // Compute coverage contributed by this viewpoint
        Map<String, Integer> loss = new HashMap<>();
        for (String d : selectedDirs.get(vid)) {
            List<String> ss = pairToSamples.get(new DirectionPair(vid, d));
            if (ss != null)
                for (String sid : ss)
                    loss.put(sid, loss.getOrDefault(sid, 0) + 1);
        }

        // Check if removing it violates coverage
        for (var e : loss.entrySet()) {
            if (cover.getOrDefault(e.getKey(), 0) - e.getValue() < 3)
                return false;
        }
        return true;
    }


    /**
     * Creates a deep copy of the selectedDirs mapping.
     */
    private Map<String, List<String>> deepCopy(Map<String, List<String>> src) {
        Map<String, List<String>> res = new HashMap<>();
        for (var e : src.entrySet())
            res.put(e.getKey(), new ArrayList<>(e.getValue()));
        return res;
    }


    private static class RouteResult {
        List<Integer> route;

        RouteResult(List<Integer> r) {
            route = r;
        }
    }

    /**
     * Builds a feasible route covering all target viewpoints starting and ending
     * at startIdx, using nearest-neighbor traversal plus BFS fallback.
     */
    private RouteResult buildLegalRouteWithBFS(
            List<Integer> targets,
            int startIdx,
            double[][] dist,
            CollisionMatrix cm,
            Instance ins) {

        int n = ins.getViewpoints().size();
        if (n == 0)
            return new RouteResult(Collections.emptyList());

        Set<Integer> remain = new HashSet<>(targets);
        List<Integer> route = new ArrayList<>();

        int curr = startIdx;
        route.add(curr);
        remain.remove(curr);

        // Nearest-neighbor with BFS fallback
        while (!remain.isEmpty()) {
            int best = -1;
            double bestD = Double.POSITIVE_INFINITY;

            for (int t : remain)
                if (cm.isConnected(curr, t) && dist[curr][t] < bestD) {
                    best = t;
                    bestD = dist[curr][t];
                }

            if (best != -1) {
                route.add(best);
                remain.remove(best);
                curr = best;
                continue;
            }

            // BFS fallback path
            List<Integer> path = bfsToAny(curr, remain, cm);
            if (path.isEmpty())
                break;

            for (int i = 1; i < path.size(); i++) {
                route.add(path.get(i));
                remain.remove(path.get(i));
            }
            curr = route.get(route.size() - 1);
        }

        // Ensure return to start
        if (!route.isEmpty() && route.get(route.size() - 1) != startIdx) {
            Set<Integer> onlyStart = Set.of(startIdx);
            List<Integer> back = bfsToAny(curr, onlyStart, cm);
            if (!back.isEmpty()) {
                for (int i = 1; i < back.size(); i++)
                    route.add(back.get(i));
            } else {
                route.add(startIdx);
            }
        }

        return new RouteResult(route);
    }

    /**
     * BFS that finds a path from a start node to any of a set of target nodes.
     */
    private List<Integer> bfsToAny(
            int start,
            Set<Integer> targets,
            CollisionMatrix cm) {

        int n = cm.size();
        boolean[] seen = new boolean[n];
        int[] parent = new int[n];
        Arrays.fill(parent, -1);

        Queue<Integer> q = new ArrayDeque<>();
        q.add(start);
        seen[start] = true;

        while (!q.isEmpty()) {
            int u = q.poll();

            for (int v = 0; v < n; v++) {
                if (cm.isConnected(u, v) && !seen[v]) {
                    parent[v] = u;

                    if (targets.contains(v)) {
                        List<Integer> path = new ArrayList<>();
                        int cur = v;
                        while (cur != -1) {
                            path.add(cur);
                            cur = parent[cur];
                        }
                        Collections.reverse(path);
                        return path;
                    }

                    seen[v] = true;
                    q.add(v);
                }
            }
        }
        return Collections.emptyList();
    }

    /**
     * Applies collision-safe 2-opt on the given route.
     * Swaps edges only when new edges respect collision constraints.
     */
    private void twoOptSafe(List<Integer> route, double[][] dist, CollisionMatrix cm) {
        if (route.size() <= 4)
            return;

        boolean improved = true;

        while (improved) {
            improved = false;
            int n = route.size();

            for (int i = 1; i < n - 2; i++) {
                for (int j = i + 1; j < n - 1; j++) {

                    int a = route.get(i - 1);
                    int b = route.get(i);
                    int c = route.get(j);
                    int d = route.get(j + 1);

                    if (!cm.isConnected(a, c) || !cm.isConnected(b, d))
                        continue;

                    double oldCost = dist[a][b] + dist[c][d];
                    double newCost = dist[a][c] + dist[b][d];

                    if (newCost + 1e-9 < oldCost) {
                        int l = i, r = j;
                        while (l < r) {
                            int tmp = route.get(l);
                            route.set(l, route.get(r));
                            route.set(r, tmp);
                            l++;
                            r--;
                        }
                        improved = true;
                    }
                }
            }
        }
    }


    /**
     * Computes the objective value:
     *   distance(route) − lambda · precisionSum(selectedDirections)
     */
    private double computeObjective(
            Instance ins,
            List<Integer> route,
            Map<String, List<String>> selectedDirs,
            double[][] dist,
            double lambda) {
        return routeDistance(route, dist) - lambda * precisionSum(ins, selectedDirs);
    }

    private static double routeDistance(List<Integer> route, double[][] dist) {
        double s = 0;
        for (int i = 0; i < route.size() - 1; i++)
            s += dist[route.get(i)][route.get(i + 1)];
        return s;
    }

    private static double precisionSum(Instance ins, Map<String, List<String>> selectedDirs) {
        double sum = 0;
        for (var e : selectedDirs.entrySet()) {
            int idx = ins.getViewpointIndex(e.getKey());
            if (idx < 0)
                continue;
            Viewpoint vp = ins.getViewpoints().get(idx);

            for (String d : e.getValue()) {
                Double p = vp.getPrecision(d);
                if (p != null && !p.isNaN() && !p.isInfinite())
                    sum += p;
            }
        }
        return sum;
    }

    /**
     * Counts how many sample points fail to reach coverage ≥ 3 with the current
     * selected directions.
     */
    private static long countUncovered(
            Instance ins,
            Map<String, List<String>> selectedDirs,
            Map<DirectionPair, List<String>> pairToSamples) {

        HashSet<DirectionPair> chosen = new HashSet<>();

        for (var e : selectedDirs.entrySet())
            for (String d : e.getValue())
                chosen.add(new DirectionPair(e.getKey(), d));

        long miss = 0;

        for (SamplePoint sp : ins.getSamplePoints()) {
            int cnt = 0;

            for (DirectionPair dp : sp.getCoveringPairs()) {
                if (chosen.contains(dp)) {
                    if (++cnt >= 3)
                        break;
                }
            }
            if (cnt < 3)
                miss++;
        }
        return miss;
    }


    /**
     * Builds an index mapping each viewpoint–direction pair to
     * the list of sample IDs it covers.
     */
    private static Map<DirectionPair, List<String>> buildPairCoverageIndex(Instance ins) {
        Map<DirectionPair, List<String>> map = new HashMap<>();

        for (SamplePoint sp : ins.getSamplePoints()) {
            String sid = sp.getId();

            for (DirectionPair dp : sp.getCoveringPairs())
                map.computeIfAbsent(dp, k -> new ArrayList<>()).add(sid);
        }
        return map;
    }
}

/**
 * HybridGreedy2OptTabu
 *
 * Purpose:
 * - Use Tabu Search under a fixed time limit to jointly optimize route order
 * and precision assignment.
 * - Allow dynamic insertion/removal of viewpoints and viewpoint–direction
 * pairs.
 * - Maintain sample coverage ≥ 3 during the search.
 * - Objective function: objective = distance - λ * totalPrecision.
 *
 * Characteristics:
 * - Time-driven search (time-limit based).
 * - Dynamic neighborhood sampling size (2000 → 6000).
 * - Dynamic Tabu tenure (40 → 200).
 * - Mixed neighborhood operators: 2-opt, swap, insert, add/remove direction,
 * add/remove viewpoint.
 * - Route feasibility is preserved using the collision matrix.
 */
class HybridGreedy2OptTabu {

    private static final long SEED = 20808220L;

    /** Maximum allowed runtime in milliseconds. */
    private static final long TIME_LIMIT_MS = 60000; // 60 seconds

    /** Range of neighborhood sample counts. */
    private static final int NEIGHBOR_MIN = 2000;
    private static final int NEIGHBOR_MAX = 6000;

    /** Range of Tabu tenure values. */
    private static final int TABU_MIN = 40;
    private static final int TABU_MAX = 200;

    private static class State {
        List<Integer> route; // Sequence of viewpoint indices (start at both ends)
        Map<Integer, Set<String>> vpDirs; // viewpointIdx → set of directionIds
        double distance;
        double precision;
        double objective;

        State(List<Integer> route,
                Map<Integer, Set<String>> vpDirs,
                double distance,
                double precision,
                double objective) {
            this.route = route;
            this.vpDirs = vpDirs;
            this.distance = distance;
            this.precision = precision;
            this.objective = objective;
        }

        /** Deep copy of the state to isolate modifications. */
        State copy() {
            List<Integer> newRoute = new ArrayList<>(route);
            Map<Integer, Set<String>> newMap = new HashMap<>();
            for (Map.Entry<Integer, Set<String>> e : vpDirs.entrySet()) {
                newMap.put(e.getKey(), new HashSet<>(e.getValue()));
            }
            return new State(newRoute, newMap, distance, precision, objective);
        }
    }

    /**
     * Main Tabu Search procedure.
     *
     * @param ins        instance containing viewpoints, distances, collision
     *                   matrix…
     * @param greedySeed initial solution from the greedy phase
     * @return improved GreedySolution or fallback to seed if constraints violated
     */
    public GreedySolution solve(Instance ins, GreedySolution greedySeed) {

        long t0 = System.currentTimeMillis();
        Random rnd = new Random(SEED);

        List<Viewpoint> vps = ins.getViewpoints();
        int N = vps.size();
        if (N == 0)
            return greedySeed;

        CollisionMatrix cm = ins.getCollisionMatrix();
        double[][] dist = ins.getDistanceMatrix();
        double lambda = ins.getWeight();

        // Index of the starting viewpoint
        int startIdx = ins.getViewpointIndex(ins.getStartViewpointId());
        if (startIdx < 0)
            startIdx = 0;

        // Precompute sample indices for each DirectionPair
        Map<DirectionPair, List<Integer>> pairToSamples = buildPairToSampleIndex(ins);

        // Build initial state from greedy solution
        State curr = buildInitialState(ins, greedySeed, startIdx, dist, lambda, pairToSamples);
        if (!isRouteLegal(curr.route, cm)) {
            // Greedy path is infeasible; return it directly
            return greedySeed;
        }
        State best = curr.copy();

        // Tabu list structures
        Deque<String> tabuQ = new ArrayDeque<>();
        Set<String> tabuSet = new HashSet<>();

        // Main loop
        while (true) {
            long elapsed = System.currentTimeMillis() - t0;
            if (elapsed > TIME_LIMIT_MS)
                break;

            // Time-adaptive neighborhood size and Tabu tenure
            double timeRatio = Math.min(1.0, elapsed / (double) TIME_LIMIT_MS);
            int NEIGH = (int) (NEIGHBOR_MIN + timeRatio * (NEIGHBOR_MAX - NEIGHBOR_MIN));
            int TABU_TENURE = (int) (TABU_MIN + timeRatio * (TABU_MAX - TABU_MIN));

            State bestNeigh = null;
            String bestMoveKey = null;

            // Neighborhood sampling
            for (int k = 0; k < NEIGH; k++) {

                State cand = curr.copy();
                String moveKey = null;

                int moveType = rnd.nextInt(7); // 0–6

                // Apply one neighborhood operator
                switch (moveType) {
                    case 0 -> moveKey = pathTwoOpt(cand, cm, rnd);
                    case 1 -> moveKey = pathSwap(cand, cm, rnd);
                    case 2 -> moveKey = pathInsert(cand, cm, rnd);
                    case 3 -> moveKey = addPositiveDirection(cand, ins, rnd);
                    case 4 -> moveKey = addViewpointPositive(cand, ins, cm, rnd);
                    case 5 -> moveKey = removeWeakDirection(cand, ins, pairToSamples, rnd);
                    case 6 -> moveKey = removeWeakViewpoint(cand, ins, cm, pairToSamples, rnd);
                }

                if (moveKey == null)
                    continue;
                if (!isRouteLegal(cand.route, cm))
                    continue;

                // Recalculate objective values
                recomputeState(cand, ins, dist, lambda, pairToSamples);

                // Tabu rule with aspiration (allow if better than global best)
                boolean isTabu = tabuSet.contains(moveKey);
                if (isTabu && cand.objective >= best.objective - 1e-9) {
                    continue;
                }

                if (bestNeigh == null || cand.objective < bestNeigh.objective) {
                    bestNeigh = cand;
                    bestMoveKey = moveKey;
                }
            }

            // No valid neighbor found
            if (bestNeigh == null)
                break;

            curr = bestNeigh;

            // Update Tabu structure
            if (bestMoveKey != null) {
                tabuQ.addLast(bestMoveKey);
                tabuSet.add(bestMoveKey);
                if (tabuQ.size() > TABU_TENURE) {
                    String old = tabuQ.removeFirst();
                    tabuSet.remove(old);
                }
            }

            // Update global best
            if (curr.objective < best.objective - 1e-9) {
                best = curr.copy();
            }
        }

        long t1 = System.currentTimeMillis();

        // Final coverage validation; fallback to greedy if violated
        if (!coverageOK(best, ins, pairToSamples)) {
            return greedySeed;
        }

        // Build final sequence
        List<SequenceItem> seq = buildSequence(ins, best);

        // Compute uncovered samples (expected to be zero)
        int[] covArr = computeCoverage(best, ins, pairToSamples);
        long uncovered = 0L;
        for (int c : covArr) {
            if (c < 3)
                uncovered++;
        }

        return new GreedySolution(
                seq,
                best.distance,
                best.precision,
                (t1 - t0),
                uncovered);
    }

    /**
     * Build a mapping from each DirectionPair to the list of sample indices it
     * covers.
     */
    private Map<DirectionPair, List<Integer>> buildPairToSampleIndex(Instance ins) {
        Map<DirectionPair, List<Integer>> map = new HashMap<>();
        List<SamplePoint> sps = ins.getSamplePoints();
        for (int si = 0; si < sps.size(); si++) {
            SamplePoint sp = sps.get(si);
            for (DirectionPair dp : sp.getCoveringPairs()) {
                map.computeIfAbsent(dp, k -> new ArrayList<>()).add(si);
            }
        }
        return map;
    }

    /**
     * Build the initial State from the greedy solution and ensure the start node is
     * at both ends.
     */
    private State buildInitialState(Instance ins,
            GreedySolution seed,
            int startIdx,
            double[][] dist,
            double lambda,
            Map<DirectionPair, List<Integer>> pairToSamples) {

        List<Integer> route = new ArrayList<>();
        Map<Integer, Set<String>> vpDirs = new HashMap<>();

        // Load viewpoint order and directions from greedy sequence
        for (SequenceItem item : seed.sequence) {
            int vidx = ins.getViewpointIndex(item.getId());
            if (vidx < 0)
                continue;
            route.add(vidx);
            Set<String> dirs = vpDirs.computeIfAbsent(vidx, k -> new HashSet<>());
            dirs.addAll(item.getAngles());
        }

        // Ensure start viewpoint is placed at both beginning and end
        if (route.isEmpty()) {
            route.add(startIdx);
            route.add(startIdx);
        } else {
            if (!route.get(0).equals(startIdx)) {
                route.add(0, startIdx);
            }
            if (!route.get(route.size() - 1).equals(startIdx)) {
                route.add(startIdx);
            }
        }

        State s = new State(route, vpDirs, 0, 0, 0);
        recomputeState(s, ins, dist, lambda, pairToSamples);
        return s;
    }

    /**
     * Recompute distance, precision, and objective for a state.
     */
    private void recomputeState(State st,
            Instance ins,
            double[][] dist,
            double lambda,
            Map<DirectionPair, List<Integer>> pairToSamples) {

        // Total distance
        double d = 0.0;
        for (int i = 0; i + 1 < st.route.size(); i++) {
            int a = st.route.get(i);
            int b = st.route.get(i + 1);
            d += dist[a][b];
        }

        // Total precision
        double p = 0.0;
        List<Viewpoint> vps = ins.getViewpoints();
        for (Map.Entry<Integer, Set<String>> e : st.vpDirs.entrySet()) {
            int vidx = e.getKey();
            Viewpoint vp = vps.get(vidx);
            for (String dir : e.getValue()) {
                p += vp.getPrecisionSafe(dir);
            }
        }

        st.distance = d;
        st.precision = p;
        st.objective = d - lambda * p;
    }

    /**
     * Check if a route is feasible according to the collision matrix.
     */
    private boolean isRouteLegal(List<Integer> rt, CollisionMatrix cm) {
        for (int i = 0; i + 1 < rt.size(); i++) {
            int a = rt.get(i);
            int b = rt.get(i + 1);
            if (!cm.isConnected(a, b))
                return false;
        }
        return true;
    }

    /**
     * Compute coverage counts for each sample.
     */
    private int[] computeCoverage(State st,
            Instance ins,
            Map<DirectionPair, List<Integer>> pairToSamples) {

        int S = ins.getSamplePoints().size();
        int[] cov = new int[S];

        List<Viewpoint> vps = ins.getViewpoints();
        for (Map.Entry<Integer, Set<String>> e : st.vpDirs.entrySet()) {
            int vidx = e.getKey();
            String vpId = vps.get(vidx).getId();
            for (String dir : e.getValue()) {
                DirectionPair dp = new DirectionPair(vpId, dir);
                List<Integer> list = pairToSamples.get(dp);
                if (list == null)
                    continue;
                for (int si : list) {
                    cov[si]++;
                }
            }
        }
        return cov;
    }

    /**
     * Check whether coverage ≥ 3 for all samples.
     */
    private boolean coverageOK(State st,
            Instance ins,
            Map<DirectionPair, List<Integer>> pairToSamples) {
        int[] cov = computeCoverage(st, ins, pairToSamples);
        for (int c : cov) {
            if (c < 3)
                return false;
        }
        return true;
    }

    /**
     * 2-opt operator: reverse a subsegment of the route.
     */
    private String pathTwoOpt(State st, CollisionMatrix cm, Random rnd) {
        List<Integer> rt = st.route;
        int L = rt.size();
        if (L < 6)
            return null;

        int i = 1 + rnd.nextInt(L - 3);
        int j = i + 1 + rnd.nextInt(Math.max(1, L - i - 2));
        if (j >= L - 1)
            return null;

        Collections.reverse(rt.subList(i, j + 1));
        if (!isRouteLegal(rt, cm))
            return null;

        return "2-" + i + "-" + j;
    }

    /**
     * Swap two inner viewpoints.
     */
    private String pathSwap(State st, CollisionMatrix cm, Random rnd) {
        List<Integer> rt = st.route;
        int L = rt.size();
        if (L < 5)
            return null;

        int i = 1 + rnd.nextInt(L - 2);
        int j = 1 + rnd.nextInt(L - 2);
        if (i == j)
            return null;

        Collections.swap(rt, i, j);
        if (!isRouteLegal(rt, cm))
            return null;

        return "S-" + i + "-" + j;
    }

    /**
     * Remove a viewpoint from one position and insert it into another.
     */
    private String pathInsert(State st, CollisionMatrix cm, Random rnd) {
        List<Integer> rt = st.route;
        int L = rt.size();
        if (L < 5)
            return null;

        int i = 1 + rnd.nextInt(L - 2);
        int j = 1 + rnd.nextInt(L - 2);
        if (i == j)
            return null;

        int node = rt.remove(i);
        if (j >= rt.size())
            j = rt.size() - 1;
        if (j < 1)
            j = 1;
        rt.add(j, node);

        if (!isRouteLegal(rt, cm))
            return null;

        return "I-" + i + "-" + j;
    }

    /**
     * Add one positive precision direction to an existing viewpoint in the route.
     */
    private String addPositiveDirection(State st, Instance ins, Random rnd) {
        List<Integer> rt = st.route;
        if (rt.isEmpty())
            return null;

        List<Viewpoint> vps = ins.getViewpoints();

        int pos = rnd.nextInt(rt.size());
        int vidx = rt.get(pos);
        Viewpoint vp = vps.get(vidx);

        Map<String, Double> pmap = vp.getPrecisionMap();
        if (pmap == null || pmap.isEmpty())
            return null;

        Set<String> current = st.vpDirs.computeIfAbsent(vidx, k -> new HashSet<>());

        // Select the direction with the highest positive precision not yet selected
        String bestDir = null;
        double bestP = 0.0;
        for (Map.Entry<String, Double> e : pmap.entrySet()) {
            String dId = e.getKey();
            double p = e.getValue();
            if (p > 0 && !current.contains(dId) && p > bestP) {
                bestP = p;
                bestDir = dId;
            }
        }
        if (bestDir == null)
            return null;

        current.add(bestDir);
        return "ADP-" + vidx + "-" + bestDir;
    }

    /**
     * Insert a new viewpoint into the route and assign it its strongest positive
     * direction.
     */
    private String addViewpointPositive(State st,
            Instance ins,
            CollisionMatrix cm,
            Random rnd) {

        List<Viewpoint> vps = ins.getViewpoints();
        int N = vps.size();

        // Candidate viewpoints not currently in the route
        Set<Integer> used = new HashSet<>(st.route);
        List<Integer> candidates = new ArrayList<>();
        for (int i = 0; i < N; i++) {
            if (!used.contains(i))
                candidates.add(i);
        }
        if (candidates.isEmpty())
            return null;

        int vidx = candidates.get(rnd.nextInt(candidates.size()));
        Viewpoint vp = vps.get(vidx);

        // Choose the direction with maximum positive precision
        String bestDir = null;
        double bestP = 0.0;
        for (Map.Entry<String, Double> e : vp.getPrecisionMap().entrySet()) {
            if (e.getValue() > bestP) {
                bestP = e.getValue();
                bestDir = e.getKey();
            }
        }
        if (bestDir == null) {
            return null;
        }

        // Find feasible insertion positions
        List<Integer> rt = st.route;
        int L = rt.size();
        List<Integer> poss = new ArrayList<>();
        for (int pos = 1; pos < L; pos++) {
            int a = rt.get(pos - 1);
            int b = rt.get(pos);
            if (cm.isConnected(a, vidx) && cm.isConnected(vidx, b)) {
                poss.add(pos);
            }
        }
        if (poss.isEmpty())
            return null;

        int insPos = poss.get(rnd.nextInt(poss.size()));
        rt.add(insPos, vidx);

        Set<String> dirs = st.vpDirs.get(vidx);
        if (dirs == null) {
            dirs = new HashSet<>();
            st.vpDirs.put(vidx, dirs);
        }
        dirs.add(bestDir);

        return "AVP-" + vidx + "-" + bestDir;
    }

    /**
     * Remove a weak direction: low precision and safe to remove (coverage still ≥
     * 3).
     */
    private String removeWeakDirection(State st,
            Instance ins,
            Map<DirectionPair, List<Integer>> pairToSamples,
            Random rnd) {

        if (st.vpDirs.isEmpty())
            return null;

        List<Viewpoint> vps = ins.getViewpoints();
        int[] cov = computeCoverage(st, ins, pairToSamples);

        // Structure to evaluate direction candidates
        class DirRef {
            int vidx;
            String dir;
            double p;

            DirRef(int v, String d, double p) {
                this.vidx = v;
                this.dir = d;
                this.p = p;
            }
        }

        // Collect all direction references
        List<DirRef> all = new ArrayList<>();
        for (Map.Entry<Integer, Set<String>> e : st.vpDirs.entrySet()) {
            int vidx = e.getKey();
            Viewpoint vp = vps.get(vidx);
            for (String d : e.getValue()) {
                double p = vp.getPrecisionSafe(d);
                all.add(new DirRef(vidx, d, p));
            }
        }
        if (all.isEmpty())
            return null;

        // Sort by ascending precision
        Collections.sort(all, new Comparator<DirRef>() {
            public int compare(DirRef a, DirRef b) {
                return Double.compare(a.p, b.p);
            }
        });

        // Try to remove the weakest feasible direction
        for (DirRef cand : all) {
            int vidx = cand.vidx;
            String dir = cand.dir;

            String vpId = vps.get(vidx).getId();
            DirectionPair dp = new DirectionPair(vpId, dir);
            List<Integer> samples = pairToSamples.get(dp);

            if (samples == null || samples.isEmpty()) {
                Set<String> set = st.vpDirs.get(vidx);
                if (set != null) {
                    set.remove(dir);
                    if (set.isEmpty())
                        st.vpDirs.remove(vidx);
                }
                return "RMD-" + vidx + "-" + dir;
            } else {
                boolean ok = true;
                for (int si : samples) {
                    if (cov[si] - 1 < 3) {
                        ok = false;
                        break;
                    }
                }
                if (!ok)
                    continue;

                Set<String> set = st.vpDirs.get(vidx);
                if (set != null) {
                    set.remove(dir);
                    if (set.isEmpty())
                        st.vpDirs.remove(vidx);
                }
                return "RMD-" + vidx + "-" + dir;
            }
        }
        return null;
    }

    /**
     * Remove a weak viewpoint: minimal precision contribution and safe removal
     * (coverage ≥ 3 and route connectivity preserved).
     */
    private String removeWeakViewpoint(State st,
            Instance ins,
            CollisionMatrix cm,
            Map<DirectionPair, List<Integer>> pairToSamples,
            Random rnd) {

        List<Integer> rt = st.route;
        int L = rt.size();
        if (L <= 2)
            return null;

        List<Viewpoint> vps = ins.getViewpoints();
        int[] cov = computeCoverage(st, ins, pairToSamples);

        // Candidate positions (exclude start)
        List<Integer> posList = new ArrayList<>();
        for (int pos = 1; pos < L - 1; pos++) {
            posList.add(pos);
        }
        if (posList.isEmpty())
            return null;

        Collections.shuffle(posList, rnd);

        for (int pos : posList) {
            int vidx = rt.get(pos);

            // Check if connectivity holds after removal
            int a = rt.get(pos - 1);
            int b = rt.get(pos + 1);
            if (!cm.isConnected(a, b)) {
                continue;
            }

            String vpId = vps.get(vidx).getId();
            Set<String> dirs = st.vpDirs.getOrDefault(vidx, Collections.<String>emptySet());

            // Simulate coverage after removal
            int[] covAfter = Arrays.copyOf(cov, cov.length);
            boolean ok = true;

            for (String d : dirs) {
                DirectionPair dp = new DirectionPair(vpId, d);
                List<Integer> smp = pairToSamples.get(dp);
                if (smp == null)
                    continue;
                for (int si : smp) {
                    covAfter[si]--;
                }
            }

            for (int c : covAfter) {
                if (c < 3) {
                    ok = false;
                    break;
                }
            }
            if (!ok)
                continue;

            // Perform removal
            rt.remove(pos);
            if (!dirs.isEmpty())
                st.vpDirs.remove(vidx);

            return "RMV-" + vidx;
        }

        return null;
    }

    /**
     * Build the final sequence of (viewpoint, directions).
     */
    private List<SequenceItem> buildSequence(Instance ins, State st) {
        List<SequenceItem> seq = new ArrayList<>();
        List<Viewpoint> vps = ins.getViewpoints();

        for (int vidx : st.route) {
            String vid = vps.get(vidx).getId();
            Set<String> dirs = st.vpDirs.getOrDefault(vidx, Collections.<String>emptySet());
            seq.add(new SequenceItem(vid, new ArrayList<>(dirs)));
        }
        return seq;
    }
}

/**
 * HybridGreedy2OptSA
 *
 * Purpose:
 * - Perform simulated annealing for joint optimization of route structure
 * and direction selection.
 * - Allow adding viewpoints and positive-precision directions.
 * - Allow adding negative-precision directions when coverage is insufficient.
 * - Allow viewpoint removal while maintaining coverage ≥ 3.
 * - Objective: distance - λ * precision.
 * - All operations preserve collision feasibility.
 */
class HybridGreedy2OptSA {

    private static final long SEED = 20808220L;

    /** Penalty applied when route edges are illegal. */
    private static final double ILLEGAL_PENALTY = 1e9;

    /** Initial temperature for simulated annealing. */
    private static final double T0 = 1500.0;
    /** Minimum temperature. */
    private static final double T_MIN = 0.1;
    /** Cooling multiplier. */
    private static final double ALPHA = 0.997;
    /** Maximum number of outer iterations. */
    private static final int MAX_ITER = 20000;
    /** Time limit for the entire SA process (ms). */
    private static final long TIME_LIMIT_MS = 90000;

    /* ===================== State Definition ===================== */

    /**
     * Search state consisting of:
     * - route: sequence of viewpoint indices,
     * - vpDirs: chosen direction IDs for each viewpoint,
     * - dist, precision, objective: evaluation metrics.
     */
    private static class State {
        List<Integer> route; // Sequence of viewpoint indices
        Map<Integer, Set<String>> vpDirs; // viewpoint index → direction set
        double dist;
        double precision;
        double objective;

        State(List<Integer> r, Map<Integer, Set<String>> m, double dis, double prec, double obj) {
            this.route = r;
            this.vpDirs = m;
            this.dist = dis;
            this.precision = prec;
            this.objective = obj;
        }

        /** Deep copy of the state. */
        State copy() {
            Map<Integer, Set<String>> m2 = new HashMap<>();
            for (var e : vpDirs.entrySet()) {
                m2.put(e.getKey(), new HashSet<>(e.getValue()));
            }
            return new State(new ArrayList<>(route), m2, dist, precision, objective);
        }
    }

    /**
     * Run the simulated annealing search using a greedy solution as initial seed.
     */
    public GreedySolution solve(Instance ins, GreedySolution greedySeed) {

        long t0 = System.currentTimeMillis();
        Random rnd = new Random(SEED);

        List<Viewpoint> vps = ins.getViewpoints();
        int N = vps.size();
        if (N == 0)
            return greedySeed;

        int startIdx = ins.getViewpointIndex(ins.getStartViewpointId());
        if (startIdx < 0)
            startIdx = 0;

        var cm = ins.getCollisionMatrix();
        var distM = ins.getDistanceMatrix();
        double lambda = ins.getWeight();

        // Build starting state from greedy solution
        State state = buildInitialState(ins, greedySeed);
        State best = state.copy();

        double T = T0;

        for (int iter = 0; iter < MAX_ITER; iter++) {

            int innerLoop = (int) (20 + T / 100.0);

            for (int k = 0; k < innerLoop; k++) {

                State neigh = state.copy();

                // Choose a neighborhood operator
                int op = rnd.nextInt(6);

                switch (op) {
                    case 0 -> saPathMove(neigh, rnd); // route modification
                    case 1 -> addPositiveDirection(neigh, ins, rnd);
                    case 2 -> addViewpointPositive(neigh, ins, rnd);
                    case 3 -> repairCoverage(neigh, ins, rnd);
                    case 4 -> removeWeakViewpoint(neigh, ins, rnd);
                    case 5 -> removeWeakDirection(neigh, ins, rnd);
                }

                // Ensure start viewpoint appears at both ends
                fixRouteStartEnd(neigh.route, startIdx);

                recomputeState(neigh, ins);

                // SA acceptance rule (lower objective is better)
                double delta = state.objective - neigh.objective;

                if (delta > 0 || Math.exp(delta / T) > rnd.nextDouble()) {
                    state = neigh;
                    if (state.objective < best.objective)
                        best = state.copy();
                }
            }

            T *= ALPHA;
            if (T < T_MIN)
                T = T_MIN;

            if (System.currentTimeMillis() - t0 > TIME_LIMIT_MS)
                break;
        }

        // Illegal routes fallback to greedy
        if (countIllegalEdges(best.route, cm) > 0)
            return greedySeed;

        List<SequenceItem> seq = new ArrayList<>();
        var vpList = ins.getViewpoints();

        for (int vidx : best.route) {
            String vid = vpList.get(vidx).getId();
            Set<String> dirs = best.vpDirs.getOrDefault(vidx, Collections.emptySet());
            seq.add(new SequenceItem(vid, new ArrayList<>(dirs)));
        }

        double totalDist = best.dist;
        double totalPrec = best.precision;
        long uncovered = 0;
        long tUsed = System.currentTimeMillis() - t0;

        return new GreedySolution(seq, totalDist, totalPrec, tUsed, uncovered);
    }

    /**
     * Build initial state by importing the route and direction selections
     * directly from the greedy solution.
     */
    private State buildInitialState(Instance ins, GreedySolution seed) {

        Map<Integer, Set<String>> m = new HashMap<>();
        List<Integer> route = new ArrayList<>();

        List<Viewpoint> vps = ins.getViewpoints();

        for (SequenceItem it : seed.sequence) {
            int vidx = ins.getViewpointIndex(it.getId());
            if (vidx >= 0) {
                route.add(vidx);
                m.put(vidx, new HashSet<>(it.getAngles()));
            }
        }

        int startIdx = ins.getViewpointIndex(ins.getStartViewpointId());
        if (startIdx < 0)
            startIdx = 0;

        fixRouteStartEnd(route, startIdx);

        State s = new State(route, m, 0, 0, 0);
        recomputeState(s, ins);
        return s;
    }

    /**
     * Recompute distance, precision, and objective for the given state.
     * Illegal transitions incur a distance penalty.
     */
    private void recomputeState(State st, Instance ins) {

        double d = 0;
        double p = 0;

        var cm = ins.getCollisionMatrix();
        var dist = ins.getDistanceMatrix();
        var vpList = ins.getViewpoints();

        // Accumulate distances and penalties
        for (int i = 0; i + 1 < st.route.size(); i++) {
            int a = st.route.get(i);
            int b = st.route.get(i + 1);

            d += dist[a][b];
            if (!cm.isConnected(a, b))
                d += ILLEGAL_PENALTY;
        }

        // Accumulate precision
        for (var e : st.vpDirs.entrySet()) {
            int vidx = e.getKey();
            Viewpoint vp = vpList.get(vidx);
            for (String dir : e.getValue()) {
                p += vp.getPrecisionSafe(dir);
            }
        }

        st.dist = d;
        st.precision = p;
        st.objective = d - ins.getWeight() * p;
    }

    /**
     * Ensure the route begins and ends with the specified starting viewpoint.
     */
    private void fixRouteStartEnd(List<Integer> rt, int startIdx) {
        if (rt.isEmpty()) {
            rt.add(startIdx);
            rt.add(startIdx);
        } else {
            if (rt.get(0) != startIdx)
                rt.add(0, startIdx);
            if (rt.get(rt.size() - 1) != startIdx)
                rt.add(startIdx);
        }
    }

    /**
     * Apply one of several route modification operations.
     */
    private void saPathMove(State st, Random rnd) {
        List<Integer> r = st.route;
        if (r.size() <= 4)
            return;

        int op = rnd.nextInt(3);

        switch (op) {
            case 0 -> swapTwo(r, rnd);
            case 1 -> smallTwoOpt(r, rnd);
            case 2 -> shiftMove(r, rnd);
        }
    }

    private void swapTwo(List<Integer> rt, Random rnd) {
        int L = rt.size();
        if (L < 5)
            return;
        int i = 1 + rnd.nextInt(L - 2);
        int j = 1 + rnd.nextInt(L - 2);
        Collections.swap(rt, i, j);
    }

    private void smallTwoOpt(List<Integer> rt, Random rnd) {
        int L = rt.size();
        if (L < 6)
            return;
        int i = 1 + rnd.nextInt(L - 3);
        int j = i + 1 + rnd.nextInt(L - i - 2);
        Collections.reverse(rt.subList(i, j + 1));
    }

    private void shiftMove(List<Integer> rt, Random rnd) {
        int L = rt.size();
        if (L < 5)
            return;
        int i = 1 + rnd.nextInt(L - 2);
        int val = rt.remove(i);
        int j = 1 + rnd.nextInt(L - 2);
        rt.add(j, val);
    }

    /**
     * Add the strongest positive-precision direction to a viewpoint in the route.
     */
    private void addPositiveDirection(State st, Instance ins, Random rnd) {
        List<Viewpoint> vps = ins.getViewpoints();

        int vidx = st.route.get(1 + rnd.nextInt(st.route.size() - 2));
        Viewpoint vp = vps.get(vidx);

        String bestDir = null;
        double bestP = 0;

        for (var e : vp.getPrecisionMap().entrySet()) {
            if (e.getValue() > bestP) {
                bestP = e.getValue();
                bestDir = e.getKey();
            }
        }

        if (bestDir != null) {
            st.vpDirs.computeIfAbsent(vidx, k -> new HashSet<>()).add(bestDir);
        }
    }

    /**
     * Insert a new viewpoint at a feasible location and assign it the best
     * positive-precision direction.
     */
    private void addViewpointPositive(State st, Instance ins, Random rnd) {

        var cm = ins.getCollisionMatrix();
        var vps = ins.getViewpoints();

        int N = vps.size();
        int newVid = rnd.nextInt(N);

        if (st.vpDirs.containsKey(newVid))
            return;

        // Attempt insertion at feasible positions
        List<Integer> r = st.route;

        for (int attempt = 0; attempt < 10; attempt++) {
            int pos = 1 + rnd.nextInt(r.size() - 1);

            int a = r.get(pos - 1);
            int b = r.get(pos);

            if (cm.isConnected(a, newVid) && cm.isConnected(newVid, b)) {
                r.add(pos, newVid);

                double bestP = Double.NEGATIVE_INFINITY;
                String bestDir = null;
                for (var e : vps.get(newVid).getPrecisionMap().entrySet()) {
                    if (e.getValue() > bestP) {
                        bestP = e.getValue();
                        bestDir = e.getKey();
                    }
                }

                if (bestDir != null) {
                    st.vpDirs.put(newVid, new HashSet<>(List.of(bestDir)));
                }

                break;
            }
        }
    }

    /**
     * For samples with insufficient coverage, add one negative-precision direction
     * that increases coverage.
     */
    private void repairCoverage(State st, Instance ins, Random rnd) {

        Map<String, Integer> cov = computeCoverage(st, ins);

        for (var e : cov.entrySet()) {
            if (e.getValue() >= 3)
                continue;

            String sid = e.getKey();
            SamplePoint sp = findSamplePoint(ins, sid);
            if (sp == null)
                continue;

            for (DirectionPair dp : sp.getCoveringPairs()) {
                int vidx = ins.getViewpointIndex(dp.getViewpointId());

                Viewpoint vp = ins.getViewpoints().get(vidx);
                double p = vp.getPrecisionSafe(dp.getDirectionId());

                if (p <= 0) {
                    st.vpDirs.computeIfAbsent(vidx, k -> new HashSet<>()).add(dp.getDirectionId());
                    break;
                }
            }
        }
    }

    private SamplePoint findSamplePoint(Instance ins, String sid) {
        for (SamplePoint sp : ins.getSamplePoints())
            if (sp.getId().equals(sid))
                return sp;
        return null;
    }

    /**
     * Compute sample coverage counts using the current direction selections.
     */
    private Map<String, Integer> computeCoverage(State st, Instance ins) {
        Map<String, Integer> cov = new HashMap<>();

        Map<DirectionPair, List<String>> index = buildPairToSample(ins);

        for (var e : st.vpDirs.entrySet()) {
            int vidx = e.getKey();
            String vid = ins.getViewpoints().get(vidx).getId();

            for (String d : e.getValue()) {

                DirectionPair dp = new DirectionPair(vid, d);

                List<String> lst = index.get(dp);
                if (lst != null) {
                    for (String sid : lst) {
                        cov.put(sid, cov.getOrDefault(sid, 0) + 1);
                    }
                }
            }
        }
        return cov;
    }

    private Map<DirectionPair, List<String>> buildPairToSample(Instance ins) {
        Map<DirectionPair, List<String>> map = new HashMap<>();
        for (SamplePoint sp : ins.getSamplePoints()) {
            for (DirectionPair dp : sp.getCoveringPairs()) {
                map.computeIfAbsent(dp, k -> new ArrayList<>()).add(sp.getId());
            }
        }
        return map;
    }

    /**
     * Remove a direction from a viewpoint if coverage remains ≥ 3.
     */
    private void removeWeakDirection(State st, Instance ins, Random rnd) {
        if (st.vpDirs.isEmpty())
            return;

        int vidx = randomKey(st.vpDirs, rnd);
        Set<String> dirs = st.vpDirs.get(vidx);
        if (dirs.size() <= 1)
            return;

        List<String> list = new ArrayList<>(dirs);

        String remove = list.get(rnd.nextInt(list.size()));
        dirs.remove(remove);

        if (dirs.isEmpty())
            st.vpDirs.remove(vidx);

        if (!coverageOK(st, ins))
            dirs.add(remove); // undo
    }

    /**
     * Remove a viewpoint from the route if coverage remains ≥ 3.
     */
    private void removeWeakViewpoint(State st, Instance ins, Random rnd) {
        if (st.route.size() <= 2)
            return;

        int pos = 1 + rnd.nextInt(st.route.size() - 2);
        int vidx = st.route.get(pos);

        st.route.remove(pos);
        var bak = st.vpDirs.remove(vidx);

        if (!coverageOK(st, ins)) {
            st.route.add(pos, vidx);
            if (bak != null)
                st.vpDirs.put(vidx, bak);
        }
    }

    private boolean coverageOK(State st, Instance ins) {
        Map<String, Integer> cov = computeCoverage(st, ins);
        for (String sid : cov.keySet())
            if (cov.get(sid) < 3)
                return false;
        return true;
    }

    private long countIllegalEdges(List<Integer> r, CollisionMatrix cm) {
        long c = 0;
        for (int i = 0; i + 1 < r.size(); i++) {
            if (!cm.isConnected(r.get(i), r.get(i + 1)))
                c++;
        }
        return c;
    }

    private <T> T randomKey(Map<T, ?> map, Random rnd) {
        int n = rnd.nextInt(map.size());
        int k = 0;
        for (T key : map.keySet()) {
            if (k == n)
                return key;
            k++;
        }
        return null;
    }

}
