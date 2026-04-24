import java.net.URI;
import java.net.http.*;
import java.util.*;

public class QuizLeaderboardApp {

    static final String BASE_URL = "https://devapigw.vidalhealthtpa.com/srm-quiz-task";
    static final String REG_NO = "RA2311003011567";

    static Set<String> seenKeys = new HashSet<>();
    static Map<String, Integer> scoreMap = new LinkedHashMap<>();

    public static void main(String[] args) throws Exception {

        System.out.println("Starting Quiz Leaderboard...");
        System.out.println("Reg No: " + REG_NO);
        System.out.println();

        HttpClient client = HttpClient.newHttpClient();

        // Step 1: Poll API 10 times
        for (int poll = 0; poll <= 9; poll++) {
            System.out.println("Fetching poll " + poll + "...");

            String url = BASE_URL + "/quiz/messages?regNo=" + REG_NO + "&poll=" + poll;

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .GET()
                    .header("Accept", "application/json")
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            System.out.println("Response: " + body);

            // Step 2: Parse and deduplicate manually (no library needed)
            parseAndProcess(body);

            if (poll < 9) {
                System.out.println("Waiting 5 seconds...\n");
                Thread.sleep(5000);
            }
        }

        // Step 3: Build leaderboard sorted by score descending
        System.out.println("\n=== LEADERBOARD ===");
        List<String[]> leaderboard = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : scoreMap.entrySet()) {
            leaderboard.add(new String[]{entry.getKey(), String.valueOf(entry.getValue())});
        }
        leaderboard.sort((a, b) -> Integer.parseInt(b[1]) - Integer.parseInt(a[1]));

        int total = 0;
        for (String[] entry : leaderboard) {
            System.out.println(entry[0] + " -> " + entry[1]);
            total += Integer.parseInt(entry[1]);
        }
        System.out.println("Total Score: " + total);

        // Step 4: Build JSON manually and submit
        StringBuilder lb = new StringBuilder();
        lb.append("[");
        for (int i = 0; i < leaderboard.size(); i++) {
            lb.append("{\"participant\":\"").append(leaderboard.get(i)[0])
              .append("\",\"totalScore\":").append(leaderboard.get(i)[1]).append("}");
            if (i < leaderboard.size() - 1) lb.append(",");
        }
        lb.append("]");

        String submitBody = "{\"regNo\":\"" + REG_NO + "\",\"leaderboard\":" + lb + "}";
        System.out.println("\nSubmitting: " + submitBody);

        HttpRequest submitRequest = HttpRequest.newBuilder()
                .uri(URI.create(BASE_URL + "/quiz/submit"))
                .POST(HttpRequest.BodyPublishers.ofString(submitBody))
                .header("Content-Type", "application/json")
                .build();

        HttpResponse<String> submitResponse = client.send(submitRequest, HttpResponse.BodyHandlers.ofString());

        System.out.println("\n=== RESULT ===");
        System.out.println(submitResponse.body());
    }

    static void parseAndProcess(String json) {
        // Extract all events from JSON manually
        int eventsStart = json.indexOf("\"events\"");
        if (eventsStart == -1) return;

        // Find each event object {}
        int i = eventsStart;
        while (i < json.length()) {
            int objStart = json.indexOf("{", i + 1);
            if (objStart == -1) break;
            int objEnd = json.indexOf("}", objStart);
            if (objEnd == -1) break;

            String event = json.substring(objStart, objEnd + 1);

            String roundId = extractValue(event, "roundId");
            String participant = extractValue(event, "participant");
            String scoreStr = extractValue(event, "score");

            if (roundId != null && participant != null && scoreStr != null) {
                String key = roundId + "|" + participant;
                int score = Integer.parseInt(scoreStr.trim());

                if (seenKeys.contains(key)) {
                    System.out.println("  [DUPLICATE] Skipped: " + participant + " " + roundId);
                } else {
                    seenKeys.add(key);
                    scoreMap.merge(participant, score, Integer::sum);
                    System.out.println("  [NEW] Added: " + participant + " +" + score);
                }
            }

            i = objEnd + 1;
        }
    }

    static String extractValue(String json, String key) {
        String search = "\"" + key + "\"";
        int keyIndex = json.indexOf(search);
        if (keyIndex == -1) return null;

        int colonIndex = json.indexOf(":", keyIndex);
        if (colonIndex == -1) return null;

        String rest = json.substring(colonIndex + 1).trim();

        if (rest.startsWith("\"")) {
            // String value
            int end = rest.indexOf("\"", 1);
            return rest.substring(1, end);
        } else {
            // Number value
            StringBuilder num = new StringBuilder();
            for (char c : rest.toCharArray()) {
                if (Character.isDigit(c) || c == '-') num.append(c);
                else if (num.length() > 0) break;
            }
            return num.length() > 0 ? num.toString() : null;
        }
    }
}
