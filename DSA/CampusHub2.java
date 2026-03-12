import java.util.*;
import java.util.stream.*;
import java.net.http.*;
import java.net.URI;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse.BodyHandlers;
import java.io.*;
import java.nio.file.*;

// =================================================================
//  CampusHub2 -- Terminal App + Firebase Firestore Backend
//  Same live database as https://campus-hub-eee1a.web.app/
//
//  Compile : javac CampusHub2.java        (Java 11+)
//  Run     : java CampusHub2
//
//  On first run, log in with your CampusHub username + password.
//  Your session is saved in ~/.campushub_session so you only
//  need to log in once per machine.
//
//  Everything you add (doubts, subjects, skills, listings)
//  is saved to Firestore and appears on the web app instantly.
// =================================================================

public class CampusHub2 {

    // ------------------------------------------------------------------
    //  ANSI COLOUR HELPERS
    // ------------------------------------------------------------------
    static final String RESET   = "\u001b[0m";
    static final String BOLD    = "\u001b[1m";
    static final String DIM     = "\u001b[2m";
    static final String BLUE    = "\u001b[94m";
    static final String CYAN    = "\u001b[96m";
    static final String GREEN   = "\u001b[92m";
    static final String YELLOW  = "\u001b[93m";
    static final String RED     = "\u001b[91m";
    static final String MAGENTA = "\u001b[95m";
    static final String GREY    = "\u001b[90m";

    static String b(String s)  { return BOLD    + s + RESET; }
    static String bl(String s) { return BLUE    + s + RESET; }
    static String cy(String s) { return CYAN    + s + RESET; }
    static String gr(String s) { return GREEN   + s + RESET; }
    static String ye(String s) { return YELLOW  + s + RESET; }
    static String re(String s) { return RED     + s + RESET; }
    static String mg(String s) { return MAGENTA + s + RESET; }
    static String dm(String s) { return DIM     + s + RESET; }

    static final int WIDE = 64;

    static String pad(String s, int w) {
        if (s == null) s = "";
        if (s.length() > w) return s.substring(0, w);
        return String.format("%-" + w + "s", s);
    }
    static String hr()       { return GREY + "-".repeat(WIDE) + RESET; }
    static String hr(char c) { return GREY + String.valueOf(c).repeat(WIDE) + RESET; }
    static String box(String title, String color) {
        String border = "=".repeat(WIDE);
        return color + BOLD + "+" + border + "+" + RESET + "\n"
             + color + BOLD + "|  " + pad(title, WIDE - 2) + "|" + RESET + "\n"
             + color + BOLD + "+" + border + "+" + RESET;
    }

    // ------------------------------------------------------------------
    //  FIREBASE CONFIG  (same project as web app)
    // ------------------------------------------------------------------
    static final String PROJECT_ID = "campus-hub-eee1a";
    static final String API_KEY    = "AIzaSyAVX6RljUFOlJO96F99EkiZPvGrRkl-M3A";

    static final String AUTH_URL =
        "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + API_KEY;
    static final String FS_BASE  =
        "https://firestore.googleapis.com/v1/projects/" + PROJECT_ID
        + "/databases/(default)/documents";

    static final HttpClient HTTP = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1).build();

    // Runtime session
    static String idToken  = null;
    static String uid      = null;
    static String userName = null;
    static String userRole = null;

    static final String SESSION_FILE =
        System.getProperty("user.home") + "/.campushub_session";

    // ------------------------------------------------------------------
    //  AUTH
    // ------------------------------------------------------------------
    static boolean login(String username, String password) {
        // Web app does: username.trim().toLowerCase() + "@campushub.app"
        String email = username.trim().toLowerCase() + "@campushub.app";
        System.out.println("  " + dm("[Auth] Trying email: " + email));
        String body  = "{\"email\":" + jsonStr(email)
                     + ",\"password\":" + jsonStr(password)
                     + ",\"returnSecureToken\":true}";
        try {
            HttpResponse<String> r = postJson(AUTH_URL, body, null);
            if (r.statusCode() != 200) {
                // Show the raw Firebase error so user knows exactly what's wrong
                String raw = r.body();
                // Try to extract nested message field from Firebase error JSON
                // Firebase returns: {"error":{"code":400,"message":"EMAIL_NOT_FOUND",...}}
                String msg = null;
                int mi = raw.indexOf("\"message\":\"");
                if (mi >= 0) {
                    mi += 11;
                    int me = raw.indexOf('"', mi);
                    if (me > mi) msg = raw.substring(mi, me);
                }
                if (msg == null) msg = raw.length() > 200 ? raw.substring(0, 200) : raw;
                System.out.println(re("  [Auth] Firebase says: " + msg));
                if (msg.contains("EMAIL_NOT_FOUND") || msg.contains("INVALID_LOGIN_CREDENTIALS")) {
                    System.out.println(ye("  [Hint] No account found for: " + email));
                    System.out.println(ye("  [Hint] Make sure you have signed up on campus-hub-eee1a.web.app first."));
                } else if (msg.contains("INVALID_PASSWORD") || msg.contains("WRONG_PASSWORD")) {
                    System.out.println(ye("  [Hint] Password is wrong for: " + email));
                } else if (msg.contains("TOO_MANY_ATTEMPTS")) {
                    System.out.println(ye("  [Hint] Too many failed attempts. Wait a few minutes or reset password on the web app."));
                }
                return false;
            }
            idToken = extractField(r.body(), "idToken");
            uid     = extractField(r.body(), "localId");
            String profile = fsGet("users/" + uid);
            userName = fsString(profile, "username");
            userRole = fsString(profile, "role");
            if (userName == null) userName = username;
            if (userRole == null) userRole = "Student";
            saveSession();
            return true;
        } catch (Exception e) {
            System.out.println(re("  [Auth] Network error: " + e.getMessage()));
            System.out.println(ye("  [Hint] Check your internet connection."));
            return false;
        }
    }

    static void saveSession() {
        try { Files.writeString(Path.of(SESSION_FILE),
            idToken + "\n" + uid + "\n" + userName + "\n" + userRole);
        } catch (Exception ignored) {}
    }

    static boolean loadSession() {
        try {
            List<String> l = Files.readAllLines(Path.of(SESSION_FILE));
            if (l.size() < 4) return false;
            idToken = l.get(0).trim(); uid      = l.get(1).trim();
            userName = l.get(2).trim(); userRole = l.get(3).trim();
            String test = fsGet("users/" + uid);
            return test != null && !test.contains("\"error\"");
        } catch (Exception e) { return false; }
    }

    static void logout() {
        idToken = uid = userName = userRole = null;
        try { Files.deleteIfExists(Path.of(SESSION_FILE)); } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------------
    //  FIRESTORE REST HELPERS
    // ------------------------------------------------------------------

    static String fsGet(String path) {
        try {
            HttpRequest.Builder rb = HttpRequest.newBuilder()
                .uri(URI.create(FS_BASE + "/" + path)).GET();
            if (idToken != null) rb.header("Authorization", "Bearer " + idToken);
            HttpResponse<String> r = HTTP.send(rb.build(), BodyHandlers.ofString());
            return r.statusCode() == 200 ? r.body() : null;
        } catch (Exception e) { return null; }
    }

    static String fsList(String coll) {
        try {
            HttpRequest.Builder rb = HttpRequest.newBuilder()
                .uri(URI.create(FS_BASE + "/" + coll)).GET();
            if (idToken != null) rb.header("Authorization", "Bearer " + idToken);
            HttpResponse<String> r = HTTP.send(rb.build(), BodyHandlers.ofString());
            return r.statusCode() == 200 ? r.body() : null;
        } catch (Exception e) { return null; }
    }

    static String fsAdd(String coll, String doc) {
        try {
            HttpResponse<String> r = postJson(FS_BASE + "/" + coll, doc, idToken);
            return r.statusCode() == 200 ? r.body() : null;
        } catch (Exception e) { return null; }
    }

    static boolean fsPatch(String path, String doc) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(FS_BASE + "/" + path))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + idToken)
                .method("PATCH", BodyPublishers.ofString(doc)).build();
            return HTTP.send(req, BodyHandlers.ofString()).statusCode() == 200;
        } catch (Exception e) { return false; }
    }

    static boolean fsSet(String path, String doc) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(FS_BASE + "/" + path))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + idToken)
                .method("PATCH", BodyPublishers.ofString(doc)).build();
            return HTTP.send(req, BodyHandlers.ofString()).statusCode() == 200;
        } catch (Exception e) { return false; }
    }

    static boolean fsDelete(String path) {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(FS_BASE + "/" + path))
                .header("Authorization", "Bearer " + idToken)
                .DELETE().build();
            return HTTP.send(req, BodyHandlers.ofString()).statusCode() == 200;
        } catch (Exception e) { return false; }
    }

    static HttpResponse<String> postJson(String url, String body, String token) throws Exception {
        HttpRequest.Builder rb = HttpRequest.newBuilder()
            .uri(URI.create(url))
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofString(body));
        if (token != null) rb.header("Authorization", "Bearer " + token);
        return HTTP.send(rb.build(), BodyHandlers.ofString());
    }

    // ------------------------------------------------------------------
    //  FIRESTORE DOCUMENT BUILDER
    // ------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    static String fsDoc(Map<String,Object> fields) {
        StringBuilder sb = new StringBuilder("{\"fields\":{");
        boolean first = true;
        for (Map.Entry<String,Object> e : fields.entrySet()) {
            if (!first) sb.append(",");
            first = false;
            sb.append("\"").append(e.getKey()).append("\":").append(fsValue(e.getValue()));
        }
        return sb.append("}}").toString();
    }

    @SuppressWarnings("unchecked")
    static String fsValue(Object v) {
        if (v == null)         return "{\"nullValue\":null}";
        if (v instanceof Boolean)  return "{\"booleanValue\":" + v + "}";
        if (v instanceof Long)     return "{\"integerValue\":\"" + v + "\"}";
        if (v instanceof Integer)  return "{\"integerValue\":\"" + v + "\"}";
        if (v instanceof Double)   return "{\"doubleValue\":" + v + "}";
        if (v instanceof String)   return "{\"stringValue\":" + jsonStr((String)v) + "}";
        if (v instanceof List) {
            List<?> list = (List<?>)v;
            StringBuilder sb = new StringBuilder("{\"arrayValue\":{\"values\":[");
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) sb.append(",");
                sb.append(fsValue(list.get(i)));
            }
            return sb.append("]}}").toString();
        }
        if (v instanceof Map) {
            Map<String,Object> map = (Map<String,Object>)v;
            StringBuilder sb = new StringBuilder("{\"mapValue\":{\"fields\":{");
            boolean f = true;
            for (Map.Entry<String,Object> e : map.entrySet()) {
                if (!f) sb.append(","); f = false;
                sb.append("\"").append(e.getKey()).append("\":").append(fsValue(e.getValue()));
            }
            return sb.append("}}}").toString();
        }
        return "{\"stringValue\":" + jsonStr(v.toString()) + "}";
    }

    // ------------------------------------------------------------------
    //  FIRESTORE DOCUMENT PARSER
    // ------------------------------------------------------------------

    static String fsString(String doc, String field) {
        if (doc == null) return null;
        String key = "\"" + field + "\":{\"stringValue\":\"";
        int i = doc.indexOf(key);
        if (i < 0) return null;
        i += key.length();
        StringBuilder sb = new StringBuilder();
        while (i < doc.length()) {
            char c = doc.charAt(i);
            if (c == '"' && doc.charAt(i - 1) != '\\') break;
            if (c == '\\' && i + 1 < doc.length()) {
                char n = doc.charAt(i + 1);
                if (n == 'n')  { sb.append('\n'); i += 2; continue; }
                if (n == '"')  { sb.append('"');  i += 2; continue; }
                if (n == '\\') { sb.append('\\'); i += 2; continue; }
            }
            sb.append(c); i++;
        }
        return sb.toString();
    }

    static long fsLong(String doc, String field) {
        if (doc == null) return 0;
        String key = "\"" + field + "\":{\"integerValue\":\"";
        int i = doc.indexOf(key);
        if (i < 0) return 0;
        i += key.length();
        StringBuilder sb = new StringBuilder();
        while (i < doc.length() && doc.charAt(i) != '"') sb.append(doc.charAt(i++));
        try { return Long.parseLong(sb.toString()); } catch (Exception e) { return 0; }
    }

    static boolean fsBool(String doc, String field) {
        if (doc == null) return false;
        String key = "\"" + field + "\":{\"booleanValue\":";
        int i = doc.indexOf(key);
        if (i < 0) return false;
        return doc.startsWith("true", i + key.length());
    }

    static List<String> fsStringArray(String doc, String field) {
        List<String> result = new ArrayList<>();
        if (doc == null) return result;
        String key = "\"" + field + "\":{\"arrayValue\":{\"values\":[";
        int start = doc.indexOf(key);
        if (start < 0) return result;
        String seg = doc.substring(start + key.length());
        int pos = 0;
        while (true) {
            String sv = "{\"stringValue\":\"";
            int idx = seg.indexOf(sv, pos);
            if (idx < 0) break;
            idx += sv.length();
            StringBuilder sb = new StringBuilder();
            while (idx < seg.length()) {
                char c = seg.charAt(idx);
                if (c == '"' && seg.charAt(idx - 1) != '\\') break;
                sb.append(c); idx++;
            }
            result.add(sb.toString());
            pos = idx;
        }
        return result;
    }

    static String fsDocId(String doc) {
        if (doc == null) return null;
        String key = "\"name\":\"";
        int i = doc.indexOf(key);
        if (i < 0) return null;
        i += key.length();
        int end = doc.indexOf('"', i);
        String name = doc.substring(i, end);
        int last = name.lastIndexOf('/');
        return last >= 0 ? name.substring(last + 1) : name;
    }

    static List<String> splitDocs(String listJson) {
        List<String> docs = new ArrayList<>();
        if (listJson == null || listJson.isBlank()) return docs;
        int pos = 0;
        while (true) {
            int start = listJson.indexOf("{\"name\":", pos);
            if (start < 0) break;
            int depth = 0, i = start;
            while (i < listJson.length()) {
                char c = listJson.charAt(i);
                if (c == '{') depth++;
                else if (c == '}') { depth--; if (depth == 0) break; }
                else if (c == '"') {
                    i++;
                    while (i < listJson.length() && listJson.charAt(i) != '"') {
                        if (listJson.charAt(i) == '\\') i++; i++;
                    }
                }
                i++;
            }
            docs.add(listJson.substring(start, i + 1));
            pos = i + 1;
        }
        return docs;
    }

    /** Parse answers array-of-maps from a doubt document */
    static List<Map<String,String>> parseAnswers(String doc) {
        List<Map<String,String>> list = new ArrayList<>();
        if (doc == null) return list;
        String key = "\"answers\":{\"arrayValue\":{\"values\":[";
        int start = doc.indexOf(key);
        if (start < 0) return list;
        String seg = doc.substring(start + key.length());
        int pos = 0;
        while (true) {
            int mi = seg.indexOf("{\"mapValue\":{\"fields\":{", pos);
            if (mi < 0) break;
            int depth = 0, i = mi;
            while (i < seg.length()) {
                char c = seg.charAt(i);
                if (c == '{') depth++;
                else if (c == '}') { depth--; if (depth == 0) break; }
                else if (c == '"') {
                    i++;
                    while (i < seg.length() && seg.charAt(i) != '"') {
                        if (seg.charAt(i) == '\\') i++; i++;
                    }
                }
                i++;
            }
            String mapSeg = seg.substring(mi, i + 1);
            Map<String,String> m = new LinkedHashMap<>();
            m.put("id",   nvl(fsString(mapSeg, "id"),   ""));
            m.put("text", nvl(fsString(mapSeg, "text"), ""));
            m.put("by",   nvl(fsString(mapSeg, "by"),   ""));
            m.put("role", nvl(fsString(mapSeg, "role"), ""));
            m.put("ai",   String.valueOf(fsBool(mapSeg, "aiGenerated")));
            m.put("ts",   String.valueOf(fsLong(mapSeg, "ts")));
            if (!m.get("text").isEmpty()) list.add(m);
            pos = i + 1;
        }
        return list;
    }

    /** Parse ltps sub-block for a given key (L/T/P/S) */
    static int[] parseLtps(String doc, String ltpsKey) {
        String outer = "\"ltps\":{\"mapValue\":{\"fields\":{";
        int oi = doc.indexOf(outer);
        if (oi < 0) return null;
        String inner = "\"" + ltpsKey + "\":{\"mapValue\":{\"fields\":{";
        int ii = doc.indexOf(inner, oi);
        if (ii < 0) return null;
        int depth = 0, i = ii;
        while (i < doc.length()) {
            char c = doc.charAt(i);
            if (c == '{') depth++;
            else if (c == '}') { depth--; if (depth == 0) break; }
            else if (c == '"') {
                i++;
                while (i < doc.length() && doc.charAt(i) != '"') {
                    if (doc.charAt(i) == '\\') i++; i++;
                }
            }
            i++;
        }
        String seg = doc.substring(ii, i + 1);
        return new int[]{(int)fsLong(seg, "total"), (int)fsLong(seg, "attended")};
    }

    static String nvl(String s, String def) { return s != null ? s : def; }

    // ------------------------------------------------------------------
    //  GROQ AI BACKEND  (same Firebase Function as web app)
    // ------------------------------------------------------------------
    static final String GROQ_FN_URL =
        "https://us-central1-campus-hub-eee1a.cloudfunctions.net/askGroq";
    static final String GROQ_API_URL =
        "https://api.groq.com/openai/v1/chat/completions";
    static final String GROQ_API_KEY =
        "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";

    static String askAI(String question, String subject) {
        System.out.println("\n  " + dm("[AI] Contacting CampusHub AI..."));
        try {
            String payload = "{\"text\":" + jsonStr(question)
                + (subject != null && !subject.isBlank()
                    ? ",\"subject\":" + jsonStr(subject) : "") + "}";
            HttpResponse<String> r = postJson(GROQ_FN_URL, payload, null);
            if (r.statusCode() == 200) {
                String ans = extractField(r.body(), "answer");
                if (ans != null && !ans.isBlank()) return stripMd(ans);
            }
        } catch (Exception ignored) {}
        // Direct fallback
        try {
            String sys = "You are CampusHub AI. Answer in plain text only, no markdown."
                + (subject != null && !subject.isBlank() ? " Subject: " + subject : "");
            String body = "{\"model\":\"llama-3.3-70b-versatile\",\"max_tokens\":800,"
                + "\"messages\":[{\"role\":\"system\",\"content\":" + jsonStr(sys) + "},"
                + "{\"role\":\"user\",\"content\":" + jsonStr(question) + "}]}";
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(GROQ_API_URL))
                .header("Content-Type","application/json")
                .header("Authorization","Bearer " + GROQ_API_KEY)
                .POST(BodyPublishers.ofString(body)).build();
            HttpResponse<String> r = HTTP.send(req, BodyHandlers.ofString());
            String c = extractField(r.body(), "content");
            if (c != null && !c.isBlank()) return stripMd(c);
        } catch (Exception ignored) {}
        return null;
    }

    static String stripMd(String s) {
        if (s == null) return "";
        return s.replaceAll("\\*\\*(.+?)\\*\\*","$1")
                .replaceAll("\\*(.+?)\\*","$1")
                .replaceAll("`(.+?)`","$1")
                .replaceAll("```[\\s\\S]*?```","")
                .replaceAll("#{1,6}\\s*","").trim();
    }

    static void printWrapped(String text, int indent, int width) {
        if (text == null || text.isBlank()) return;
        String pd = " ".repeat(indent);
        for (String line : text.split("\n")) {
            if (line.isBlank()) { System.out.println(); continue; }
            while (line.length() > width) {
                int cut = line.lastIndexOf(' ', width);
                if (cut < 0) cut = width;
                System.out.println(pd + line.substring(0, cut));
                line = line.substring(cut).stripLeading();
            }
            System.out.println(pd + line);
        }
    }

    // ------------------------------------------------------------------
    //  JSON HELPERS
    // ------------------------------------------------------------------
    static String jsonStr(String s) {
        if (s == null) return "null";
        return "\"" + s.replace("\\","\\\\").replace("\"","\\\"")
                       .replace("\n","\\n").replace("\r","\\r")
                       .replace("\t","\\t") + "\"";
    }

    static String extractField(String json, String field) {
        if (json == null) return null;
        String key = "\"" + field + "\":\"";
        int start = json.indexOf(key);
        if (start < 0) return null;
        start += key.length();
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '"' && json.charAt(i - 1) != '\\') break;
            if (c == '\\' && i + 1 < json.length()) {
                char n = json.charAt(i + 1);
                if (n == 'n')  { sb.append('\n'); i++; }
                else if (n == '"')  { sb.append('"');  i++; }
                else if (n == '\\') { sb.append('\\'); i++; }
                else sb.append(c);
            } else sb.append(c);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------
    //  DATA MODELS
    // ------------------------------------------------------------------
    static class LTPS { int total, attended; LTPS(int t,int a){total=t;attended=a;} }

    static class Subject {
        String id, name; int total, attended; long createdAt;
        Map<String,LTPS> ltps = new LinkedHashMap<>();
        Subject(String id,String name,int total,int attended,long createdAt){
            this.id=id;this.name=name;this.total=total;this.attended=attended;this.createdAt=createdAt;
        }
    }

    static class Doubt {
        String id, text, subject, status, postedBy, aiAnswer, ownerUid;
        int votes; List<String> voters = new ArrayList<>();
        List<Map<String,String>> answers = new ArrayList<>();
        long createdAt;
    }

    static class Skill {
        String id,name,type,user,role,desc,avail,ownerUid;
        List<String> tags = new ArrayList<>(); long createdAt;
    }

    static class MarketItem {
        String id,title,cat,subject,sem,seller,condition,desc,ownerUid;
        int price; long createdAt;
    }

    static class Notification {
        String id,type,title,body,from; boolean read; long ts;
    }

    // ------------------------------------------------------------------
    //  IN-MEMORY STORE
    // ------------------------------------------------------------------
    static List<Subject>      subjects  = new ArrayList<>();
    static List<Doubt>        doubts    = new ArrayList<>();
    static List<Skill>        skills    = new ArrayList<>();
    static List<MarketItem>   market    = new ArrayList<>();
    static List<Notification> inbox     = new ArrayList<>();
    static Map<String,String> timetable = new HashMap<>();

    static final String[] DAYS    = {"Mon","Tue","Wed","Thu","Fri","Sat"};
    static final String[] PERIODS = {"P1","P2","P3","P4","P5","P6","P7","P8"};
    static final String[][] LTPS_META = {
        {"L","Lecture","[L]"},{"T","Tutorial","[T]"},
        {"P","Practical","[P]"},{"S","Skill","[S]"}
    };

    // ------------------------------------------------------------------
    //  LOAD FROM FIRESTORE
    // ------------------------------------------------------------------
    static void loadAllData() {
        System.out.println("  " + dm("[DB] Loading data from Firestore..."));
        subjects.clear(); doubts.clear(); skills.clear();
        market.clear();   inbox.clear();  timetable.clear();

        // Subjects (per-user)
        for (String doc : splitDocs(fsList("users/" + uid + "/subjects"))) {
            Subject s = new Subject(fsDocId(doc), fsString(doc,"name"),
                (int)fsLong(doc,"total"), (int)fsLong(doc,"attended"), fsLong(doc,"createdAt"));
            for (String[] m : LTPS_META) {
                int[] v = parseLtps(doc, m[0]);
                if (v != null && v[0] > 0) s.ltps.put(m[0], new LTPS(v[0], v[1]));
            }
            if (s.name != null) subjects.add(s);
        }
        subjects.sort(Comparator.comparingLong(s -> s.createdAt));

        // Timetable (per-user)
        String ttDoc = fsGet("users/" + uid + "/meta/timetable");
        if (ttDoc != null) {
            String slotKey = "\"slots\":{\"mapValue\":{\"fields\":{";
            int si = ttDoc.indexOf(slotKey);
            if (si >= 0) {
                String body = ttDoc.substring(si + slotKey.length());
                int pos = 0;
                while (true) {
                    int qi = body.indexOf('"', pos);
                    if (qi < 0) break;
                    int qi2 = body.indexOf('"', qi + 1);
                    if (qi2 < 0) break;
                    String slotK = body.substring(qi + 1, qi2);
                    if (slotK.startsWith("}") || slotK.isBlank()) { pos = qi2 + 1; continue; }
                    String svKey = ":{\"stringValue\":\"";
                    int svi = body.indexOf(svKey, qi2);
                    if (svi < 0) break;
                    svi += svKey.length();
                    int sve = body.indexOf('"', svi);
                    if (sve < 0) break;
                    String val = body.substring(svi, sve);
                    if (!slotK.isBlank() && !val.isBlank()) timetable.put(slotK, val);
                    pos = sve + 1;
                }
            }
        }

        // Doubts (global)
        for (String doc : splitDocs(fsList("doubts"))) {
            Doubt d = new Doubt();
            d.id       = fsDocId(doc); d.text     = fsString(doc,"text");
            d.subject  = fsString(doc,"subject"); d.status   = nvl(fsString(doc,"status"),"Pending");
            d.postedBy = fsString(doc,"postedBy"); d.ownerUid = fsString(doc,"ownerUid");
            d.aiAnswer = fsString(doc,"aiAnswer");
            d.votes    = (int)fsLong(doc,"votes");
            d.voters   = fsStringArray(doc,"voters");
            d.answers  = parseAnswers(doc);
            d.createdAt = fsLong(doc,"createdAt");
            if (d.text != null) doubts.add(d);
        }
        doubts.sort(Comparator.comparingLong((Doubt d) -> d.createdAt).reversed());

        // Skills (global)
        for (String doc : splitDocs(fsList("skills"))) {
            Skill s = new Skill();
            s.id = fsDocId(doc); s.name = fsString(doc,"name"); s.type = fsString(doc,"type");
            s.user = fsString(doc,"user"); s.role = fsString(doc,"role");
            s.desc = fsString(doc,"desc"); s.avail = fsString(doc,"avail");
            s.ownerUid = fsString(doc,"ownerUid");
            s.tags = fsStringArray(doc,"tags"); s.createdAt = fsLong(doc,"createdAt");
            if (s.name != null) skills.add(s);
        }
        skills.sort(Comparator.comparingLong((Skill s) -> s.createdAt).reversed());

        // Market (global)
        for (String doc : splitDocs(fsList("market"))) {
            MarketItem m = new MarketItem();
            m.id = fsDocId(doc); m.title = fsString(doc,"title"); m.cat = fsString(doc,"cat");
            m.subject = fsString(doc,"subject"); m.sem = fsString(doc,"sem");
            m.seller = fsString(doc,"seller"); m.condition = fsString(doc,"condition");
            m.desc = fsString(doc,"desc"); m.ownerUid = fsString(doc,"ownerUid");
            m.price = (int)fsLong(doc,"price"); m.createdAt = fsLong(doc,"createdAt");
            if (m.title != null) market.add(m);
        }
        market.sort(Comparator.comparingLong((MarketItem m) -> m.createdAt).reversed());

        // Inbox (per-user)
        for (String doc : splitDocs(fsList("users/" + uid + "/inbox"))) {
            Notification n = new Notification();
            n.id = fsDocId(doc); n.type = fsString(doc,"type");
            n.title = fsString(doc,"title"); n.body = fsString(doc,"body");
            n.from = fsString(doc,"from"); n.read = fsBool(doc,"read");
            n.ts = fsLong(doc,"ts");
            if (n.title != null) inbox.add(n);
        }
        inbox.sort(Comparator.comparingLong((Notification n) -> n.ts).reversed());

        System.out.println("  " + gr("[DB] Loaded: " + subjects.size() + " subjects, "
            + doubts.size() + " doubts, " + skills.size() + " skills, "
            + market.size() + " market, " + inbox.size() + " notifications."));
    }

    // ------------------------------------------------------------------
    //  SAVE HELPERS
    // ------------------------------------------------------------------

    static boolean saveSubject(Subject s) {
        Map<String,Object> ltpsMap = new LinkedHashMap<>();
        for (Map.Entry<String,LTPS> e : s.ltps.entrySet()) {
            Map<String,Object> v = new LinkedHashMap<>();
            v.put("total",(long)e.getValue().total); v.put("attended",(long)e.getValue().attended);
            ltpsMap.put(e.getKey(), v);
        }
        Map<String,Object> f = new LinkedHashMap<>();
        f.put("id",s.id); f.put("name",s.name);
        f.put("total",(long)s.total); f.put("attended",(long)s.attended);
        f.put("ltps",ltpsMap);
        f.put("createdAt", s.createdAt > 0 ? s.createdAt : System.currentTimeMillis());
        return fsSet("users/" + uid + "/subjects/" + s.id, fsDoc(f));
    }

    static void saveTimetable() {
        Map<String,Object> slots = new LinkedHashMap<>(timetable);
        Map<String,Object> doc   = new LinkedHashMap<>();
        doc.put("slots", slots);
        fsSet("users/" + uid + "/meta/timetable", fsDoc(doc));
    }

    static String addDoubt(String text, String subject) {
        Map<String,Object> f = new LinkedHashMap<>();
        f.put("text",text); f.put("subject", subject != null ? subject : "");
        f.put("votes",0L); f.put("voters",new ArrayList<>());
        f.put("status","Pending"); f.put("postedBy","anon"); f.put("ownerUid",uid);
        f.put("answers",new ArrayList<>()); f.put("createdAt",System.currentTimeMillis());
        String r = fsAdd("doubts", fsDoc(f));
        return r != null ? fsDocId(r) : null;
    }

    static boolean saveDoubt(Doubt d) {
        List<Object> ansList = new ArrayList<>();
        for (Map<String,String> a : d.answers) {
            Map<String,Object> am = new LinkedHashMap<>();
            am.put("id", nvl(a.get("id"), "a" + System.currentTimeMillis()));
            am.put("text", nvl(a.get("text"), ""));
            am.put("by",   nvl(a.get("by"),   ""));
            am.put("role", nvl(a.get("role"), ""));
            am.put("aiGenerated", Boolean.parseBoolean(a.getOrDefault("ai","false")));
            am.put("pinned", false);
            long ts; try { ts = Long.parseLong(a.getOrDefault("ts","0")); } catch(Exception e){ts=0;}
            am.put("ts", ts > 0 ? ts : System.currentTimeMillis());
            ansList.add(am);
        }
        Map<String,Object> f = new LinkedHashMap<>();
        f.put("votes",(long)d.votes); f.put("voters",d.voters);
        f.put("status",d.status); f.put("answers",ansList);
        if (d.aiAnswer != null) {
            f.put("aiAnswer",d.aiAnswer);
            f.put("aiAnsweredAt",System.currentTimeMillis());
        }
        return fsPatch("doubts/" + d.id, fsDoc(f));
    }

    static String addSkill(String name,String type,String desc,String avail,List<String> tags) {
        Map<String,Object> f = new LinkedHashMap<>();
        f.put("name",name); f.put("type",type); f.put("desc",desc);
        f.put("avail",avail); f.put("tags",tags);
        f.put("user",userName); f.put("role",userRole); f.put("ownerUid",uid);
        f.put("rating",null); f.put("sessions",0L);
        f.put("createdAt",System.currentTimeMillis());
        String r = fsAdd("skills", fsDoc(f));
        return r != null ? fsDocId(r) : null;
    }

    static String addMarketItem(String title,String cat,String sub,String sem,
                                int price,String cond,String desc) {
        Map<String,Object> f = new LinkedHashMap<>();
        f.put("title",title); f.put("cat",cat); f.put("subject",sub);
        f.put("sem",sem); f.put("price",(long)price);
        f.put("condition", cond != null ? cond : "");
        f.put("desc",desc); f.put("seller",userName); f.put("ownerUid",uid);
        f.put("createdAt",System.currentTimeMillis());
        String r = fsAdd("market", fsDoc(f));
        return r != null ? fsDocId(r) : null;
    }

    static void addInbox(String toUid,String type,String title,String body,String from) {
        Map<String,Object> f = new LinkedHashMap<>();
        f.put("type",type); f.put("title",title); f.put("body",body);
        f.put("from", from != null ? from : ""); f.put("read",false);
        f.put("ts",System.currentTimeMillis());
        fsAdd("users/" + toUid + "/inbox", fsDoc(f));
    }

    // ------------------------------------------------------------------
    //  UTILITY
    // ------------------------------------------------------------------
    static int attPct(Subject s) {
        return s.total > 0 ? (int)Math.round(s.attended*100.0/s.total) : 0;
    }
    static String attLabel(int p) {
        if (p >= 85) return gr("[Safe]");
        if (p >= 80) return ye("[Borderline]");
        return re("[At Risk]");
    }
    static int classesNeeded(Subject s) {
        if (attPct(s) >= 85) return 0;
        return (int)Math.ceil((0.85*s.total - s.attended)/0.15);
    }
    static String timeAgo(long ts) {
        long d = (System.currentTimeMillis()-ts)/1000;
        if (d < 60)    return "just now";
        if (d < 3600)  return (d/60)+"m ago";
        if (d < 86400) return (d/3600)+"h ago";
        return (d/86400)+"d ago";
    }
    static Map<String,Integer> getAffectedSlots(String day) {
        Map<String,Integer> map = new HashMap<>();
        for (int pi = 0; pi < PERIODS.length; pi++) {
            String val = timetable.get(day+"_"+pi);
            if (val != null) { String name = val.split("\\|\\|")[0]; map.merge(name,1,Integer::sum); }
        }
        return map;
    }

    // ------------------------------------------------------------------
    //  INPUT HELPERS
    // ------------------------------------------------------------------
    static final Scanner sc = new Scanner(System.in);
    static String prompt(String label) {
        System.out.print("  " + CYAN + label + RESET + " ");
        return sc.nextLine().trim();
    }
    static boolean confirm(String msg) { return prompt(msg+" (y/n):").equalsIgnoreCase("y"); }
    static void pressEnter() {
        System.out.print("\n  " + DIM + "Press Enter to continue..." + RESET + " ");
        sc.nextLine();
    }
    static void clear() { System.out.print("\033[H\033[2J"); System.out.flush(); }

    // ------------------------------------------------------------------
    //  LOGIN SCREEN
    // ------------------------------------------------------------------
    static void loginScreen() {
        clear();
        System.out.println(BLUE + BOLD);
  System.out.println("  ██████  ███████ ███    ███ ██████  ██    ██ ███████ ");
  System.out.println("  ██      ██   ██ ████  ████ ██  ██  ██    ██ ██      ");
  System.out.println("  ██      ███████ ██ ████ ██ ██████  ██    ██ ███████ ");
  System.out.println("  ██      ██   ██ ██  ██  ██ ██      ██    ██      ██ ");
  System.out.println("  ██████  ██   ██ ██      ██ ██      ████████ ███████ ");
  System.out.println("");
        System.out.println(RESET);
        System.out.println("  " + dm("Log in with the same username & password as campus-hub-eee1a.web.app"));
        System.out.println("  " + dm("Data is shared live between this terminal and the web app.\n"));
        while (true) {
            String username = prompt("Username:");
            if (username.isEmpty()) continue;
            String password = prompt("Password:");
            System.out.println("\n  " + dm("[Auth] Signing in..."));
            if (login(username, password)) {
                System.out.println("  " + gr("[Auth] Signed in as " + userName + " (" + userRole + ")"));
                break;
            }
        }
    }

    // ------------------------------------------------------------------
    //  HEADER
    // ------------------------------------------------------------------
    static void printHeader() {
        long unread  = inbox.stream().filter(n -> !n.read).count();
        long pending = doubts.stream().filter(d -> "Pending".equals(d.status)).count();
        System.out.println(BLUE + BOLD);
        System.out.println("  +================================================================+");
        System.out.println("  |  CAMPUSHUB Terminal  [Live Firestore: campus-hub-eee1a]        |");
        System.out.println("  +================================================================+");
        System.out.println(RESET);
        System.out.printf("  User: %s (%s)   %s   %s%n",
            b(userName), cy(userRole),
            unread  > 0 ? re("["+unread+" unread]")         : dm("[0 unread]"),
            pending > 0 ? ye("["+pending+" pending doubts]"): gr("[0 pending]"));
        System.out.println();
    }

    // ------------------------------------------------------------------
    //  SPLASH
    // ------------------------------------------------------------------
    static void splash() {
        clear();
        System.out.println(BLUE + BOLD);
        System.out.println("   ██████╗  █████╗ ███╗   ███╗██████╗ ██╗   ██╗███████╗");
        System.out.println("  ██╔════╝ ██╔══██╗████╗ ████║██╔══██╗██║   ██║██╔════╝");
        System.out.println("  ██║      ███████║██╔████╔██║██████╔╝██║   ██║███████╗");
        System.out.println("  ██║      ██╔══██║██║╚██╔╝██║██╔═══╝ ██║   ██║╚════██║");
        System.out.println("  ╚██████╗ ██║  ██║██║ ╚═╝ ██║██║     ╚██████╔╝███████║");
        System.out.println("   ╚═════╝ ╚═╝  ╚═╝╚═╝     ╚═╝╚═╝      ╚═════╝ ╚══════╝");
        System.out.println(RESET);
        System.out.println("         " + mg(b("H U B")) + "  " + dm("-- Your Academic Companion"));
        System.out.println("         " + dm("Terminal v2  |  Live Firebase Firestore  |  AI-Powered"));
        System.out.println();
        System.out.println("  " + gr("Same DB as:") + " https://campus-hub-eee1a.web.app/");
        System.out.println("  " + cy("Features:")  + " Doubts+AI, Attendance, Timetable, Skills, Marketplace, Inbox");
        System.out.println();
    }

    // ------------------------------------------------------------------
    //  MAIN MENU
    // ------------------------------------------------------------------
    static void mainMenu() {
        while (true) {
            clear();
            printHeader();
            System.out.println("  " + hr());
            System.out.println("  " + b("MAIN MENU"));
            System.out.println("  " + hr());
            String[][] items = {
                {"1","Dashboard",     "Stats overview"},
                {"2","Doubt Forum",   "Browse, post, vote & AI answers"},
                {"3","Attendance",    "Track subject-wise attendance"},
                {"4","Timetable",     "View & edit weekly schedule"},
                {"5","Holiday Sim",   "Check skip impact on attendance"},
                {"6","Skill Exchange","Offer or request peer help"},
                {"7","Marketplace",   "Buy & sell notes and books"},
                {"8","Inbox",         "Notifications & messages"},
                {"R","Refresh",       "Reload all data from Firestore"},
                {"0","Logout & Exit", ""},
            };
            for (String[] item : items) {
                String num  = item[0].equals("0") ? re(item[0]) : cy(item[0]);
                String desc = item[2].isEmpty() ? "" : dm("  -- "+item[2]);
                System.out.println("  "+num+"  "+b(item[1])+desc);
            }
            System.out.println();
            String choice = prompt("-> Choose option:").toUpperCase();
            switch (choice) {
                case "1" -> viewDashboard();
                case "2" -> viewDoubts();
                case "3" -> viewAttendance();
                case "4" -> viewTimetable();
                case "5" -> viewSimulation();
                case "6" -> viewSkills();
                case "7" -> viewMarketplace();
                case "8" -> viewInbox();
                case "R" -> { System.out.println("\n  "+dm("[DB] Refreshing...")); loadAllData(); pressEnter(); }
                case "0" -> { logout(); System.out.println("\n  "+gr("Logged out. Goodbye!\n")); System.exit(0); }
                default  -> { System.out.println("  "+re("Invalid.")); pressEnter(); }
            }
        }
    }

    // ------------------------------------------------------------------
    //  1. DASHBOARD
    // ------------------------------------------------------------------
    static void viewDashboard() {
        clear();
        System.out.println("\n  "+box("DASHBOARD -- Overview", BLUE)+"\n");
        int tC=subjects.stream().mapToInt(s->s.total).sum();
        int tA=subjects.stream().mapToInt(s->s.attended).sum();
        int ov=tC>0?(int)Math.round(tA*100.0/tC):0;
        String oCol=ov>=85?GREEN:ov>=80?YELLOW:RED;
        long pendD=doubts.stream().filter(d->"Pending".equals(d.status)).count();
        long unread=inbox.stream().filter(n->!n.read).count();
        System.out.println("  "+hr());
        System.out.println("  "+b("QUICK STATS"));
        System.out.println("  "+hr());
        System.out.printf("  Overall Attendance : %s%s%d%%%s  (%d/%d classes)%n",oCol,BOLD,ov,RESET,tA,tC);
        System.out.printf("  Pending Doubts     : %s%n", ye(b(String.valueOf(pendD))));
        System.out.printf("  Skills Listed      : %s%n", cy(b(String.valueOf(skills.size()))));
        System.out.printf("  Marketplace Items  : %s%n", mg(b(String.valueOf(market.size()))));
        System.out.printf("  Unread Inbox       : %s%n", unread>0?re(b(String.valueOf(unread))):gr(b("0")));
        List<Subject> atRisk=subjects.stream().filter(s->attPct(s)<85).collect(Collectors.toList());
        System.out.println("\n  "+hr());
        if(atRisk.isEmpty()) System.out.println("  "+gr("[OK] All subjects above 85%."));
        else {
            System.out.println("  "+b("WARNING -- ATTENDANCE ALERTS")); System.out.println("  "+hr());
            for(Subject s:atRisk) System.out.printf("  %s %s %s -- Need %s to reach 85%%%n",
                re("[!]"),b(pad(s.name,20)),re(attPct(s)+"%"),ye(classesNeeded(s)+" more classes"));
        }
        System.out.println("\n  "+hr()); System.out.println("  "+b("LATEST DOUBTS (top 3)")); System.out.println("  "+hr());
        doubts.stream().limit(3).forEach(d->{
            String sc2="Answered".equals(d.status)?GREEN:YELLOW;
            System.out.printf("  - %s  %s[%s]%s  votes:%s%n",pad(d.text,40),sc2,d.status,RESET,dm(String.valueOf(d.votes)));
        });
        System.out.println(); pressEnter();
    }

    // ------------------------------------------------------------------
    //  2. DOUBT FORUM
    // ------------------------------------------------------------------
    static void viewDoubts() {
        while (true) {
            clear();
            System.out.println("\n  "+box("DOUBT FORUM  [AI-Powered + Live Firestore]", CYAN)+"\n");
            List<Doubt> sorted = doubts.stream()
                .sorted(Comparator.comparingInt((Doubt d)->d.answers.isEmpty()&&d.aiAnswer==null?0:1)
                    .thenComparingInt((Doubt d)->-d.votes)).collect(Collectors.toList());

            System.out.printf("  %-4s %-34s %-18s %-13s %s%n","#","Doubt","Subject","Status","Votes");
            System.out.println("  "+hr('-'));
            for(int i=0;i<sorted.size();i++){
                Doubt d=sorted.get(i);
                String sc2="Answered".equals(d.status)?GREEN:"Explained in Class".equals(d.status)?CYAN:YELLOW;
                String aiTag=d.aiAnswer!=null&&!d.aiAnswer.isBlank()?mg("[AI]"):"";
                String ansTag=d.answers.isEmpty()?"":gr("[ans]");
                System.out.printf("  %s %-34s %s %-13s  %s %s%s%n",
                    cy(pad(String.valueOf(i+1),3)),pad(d.text,34),
                    dm(pad(d.subject==null?"-":d.subject,18)),
                    sc2+pad(d.status,13)+RESET,ye("^"+d.votes),ansTag,aiTag);
            }
            System.out.println();
            System.out.println("  "+cy("P")+" Post    "+cy("V")+" Vote    "+cy("A")+" Answer  "+cy("I")+" Ask AI  "+cy("R")+" Read");
            System.out.println("  "+cy("S")+" Status  "+cy("D")+" Delete  "+cy("F")+" Filter  "+cy("0")+" Back");
            System.out.println();

            String choice=prompt("-> Action:").toUpperCase();
            if(choice.equals("0")) return;

            switch(choice){
                case "P" -> {
                    String text=prompt("Question:");
                    if(text.isEmpty()){System.out.println(re("  Empty."));pressEnter();continue;}
                    System.out.print("  Subjects: ");
                    for(int i=0;i<subjects.size();i++) System.out.print(cy(String.valueOf(i+1))+" "+subjects.get(i).name+"  ");
                    System.out.println();
                    String sc2=prompt("Subject # (Enter to skip):"); String sub="";
                    try{sub=subjects.get(Integer.parseInt(sc2)-1).name;}catch(Exception ignored){}
                    System.out.println("  "+dm("[DB] Posting..."));
                    String newId=addDoubt(text,sub);
                    if(newId!=null){
                        Doubt nd=new Doubt(); nd.id=newId; nd.text=text; nd.subject=sub;
                        nd.status="Pending"; nd.postedBy="anon"; nd.ownerUid=uid;
                        nd.createdAt=System.currentTimeMillis(); doubts.add(0,nd);
                        System.out.println(gr("  [OK] Doubt posted -- visible on web app!"));
                        if(confirm("  Get an AI answer now?")){
                            String ai=askAI(text,sub);
                            if(ai!=null){
                                nd.aiAnswer=ai; nd.status="Answered";
                                Map<String,Object> f=new LinkedHashMap<>();
                                f.put("aiAnswer",ai); f.put("aiAnsweredAt",System.currentTimeMillis()); f.put("status","Answered");
                                fsPatch("doubts/"+nd.id,fsDoc(f));
                                System.out.println("\n  "+mg(b("[AI] CampusHub AI:"))+"\n");
                                printWrapped(ai,4,WIDE-4);
                            }else System.out.println("  "+re("[AI] Unavailable."));
                        }
                    }else System.out.println(re("  [DB] Failed. Check connection."));
                    pressEnter();
                }
                case "I" -> {
                    String ns=prompt("Doubt # to get AI answer:");
                    try{
                        Doubt d=sorted.get(Integer.parseInt(ns)-1);
                        String ai=askAI(d.text,d.subject);
                        if(ai!=null){
                            d.aiAnswer=ai; d.status="Answered";
                            Map<String,Object> f=new LinkedHashMap<>();
                            f.put("aiAnswer",ai); f.put("aiAnsweredAt",System.currentTimeMillis()); f.put("status","Answered");
                            fsPatch("doubts/"+d.id,fsDoc(f));
                            clear(); System.out.println("\n  "+box("AI ANSWER",MAGENTA)+"\n");
                            System.out.println("  "+b("Q: ")+d.text);
                            System.out.println("  "+dm("Subject: "+(d.subject==null?"-":d.subject)));
                            System.out.println("\n  "+mg(b("[AI] CampusHub AI:"))+"\n");
                            printWrapped(ai,4,WIDE-4);
                            System.out.println("\n  "+dm("[DB] Saved to Firestore."));
                        }else System.out.println("  "+re("[AI] Unavailable."));
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                case "V" -> {
                    String ns=prompt("Doubt # to vote:");
                    try{
                        Doubt d=sorted.get(Integer.parseInt(ns)-1);
                        boolean voted=d.voters.contains(uid);
                        if(voted){d.voters.remove(uid);d.votes--;}else{d.voters.add(uid);d.votes++;}
                        Map<String,Object> f=new LinkedHashMap<>(); f.put("votes",(long)d.votes); f.put("voters",d.voters);
                        boolean ok=fsPatch("doubts/"+d.id,fsDoc(f));
                        System.out.println(ok?(voted?ye("  [v] Vote removed."):gr("  [^] Voted!")):re("  [DB] Failed."));
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                case "R" -> {
                    String ns=prompt("Doubt # to read:");
                    try{
                        Doubt d=sorted.get(Integer.parseInt(ns)-1); clear();
                        System.out.println("\n  "+box("DOUBT DETAILS",CYAN)+"\n");
                        System.out.println("  "+b("Question: ")+d.text);
                        System.out.printf("  Subject: %s   Status: %s   Votes: %s%n",
                            cy(d.subject==null?"-":d.subject),
                            "Answered".equals(d.status)?gr(d.status):ye(d.status),ye("^"+d.votes));
                        System.out.println("  Posted: "+dm(timeAgo(d.createdAt)));
                        if(d.aiAnswer!=null&&!d.aiAnswer.isBlank()){
                            System.out.println("\n  "+hr()); System.out.println("  "+mg(b("[AI] CampusHub AI:"))+"\n");
                            printWrapped(d.aiAnswer,4,WIDE-4);
                        }
                        if(!d.answers.isEmpty()){
                            System.out.println("\n  "+hr()+"\n  "+b("PEER ANSWERS")+"\n  "+hr());
                            for(Map<String,String> a:d.answers){
                                String badge="Faculty".equals(a.get("role"))?ye("[Faculty]"):bl("[Student]");
                                if("true".equals(a.get("ai"))) badge=mg("[AI]");
                                long ts=0; try{ts=Long.parseLong(a.getOrDefault("ts","0"));}catch(Exception ignored){}
                                System.out.println("\n  "+badge+" "+b(nvl(a.get("by"),"?"))+"  "+dm(ts>0?timeAgo(ts):""));
                                printWrapped(a.get("text"),4,WIDE-4);
                            }
                        }
                        if(d.aiAnswer==null&&d.answers.isEmpty())
                            System.out.println("\n  "+dm("No answers yet. Use [I] to ask AI."));
                        System.out.println();
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                case "A" -> {
                    String ns=prompt("Doubt # to answer:");
                    try{
                        Doubt d=sorted.get(Integer.parseInt(ns)-1);
                        String text=prompt("Your answer:");
                        if(text.isEmpty()){System.out.println(re("  Empty."));pressEnter();continue;}
                        Map<String,String> a=new LinkedHashMap<>();
                        a.put("id","a_"+System.currentTimeMillis()); a.put("text",text);
                        a.put("by",userName); a.put("role",userRole);
                        a.put("ai","false"); a.put("ts",String.valueOf(System.currentTimeMillis()));
                        d.answers.add(a); d.status="Answered";
                        boolean ok=saveDoubt(d);
                        System.out.println(ok?gr("  [OK] Answer posted!"):re("  [DB] Failed."));
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                case "S" -> {
                    String ns=prompt("Doubt # to update:");
                    try{
                        Doubt d=sorted.get(Integer.parseInt(ns)-1);
                        System.out.println("  "+cy("1")+" Pending  "+cy("2")+" Answered  "+cy("3")+" Explained in Class");
                        String st=prompt("Status #:");
                        Map<String,String> sm=new LinkedHashMap<>();
                        sm.put("1","Pending"); sm.put("2","Answered"); sm.put("3","Explained in Class");
                        if(sm.containsKey(st)){
                            d.status=sm.get(st);
                            Map<String,Object> f=new LinkedHashMap<>(); f.put("status",d.status);
                            boolean ok=fsPatch("doubts/"+d.id,fsDoc(f));
                            System.out.println(ok?gr("  [OK] Status -> "+d.status):re("  [DB] Failed."));
                        }else System.out.println(re("  Invalid."));
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                case "D" -> {
                    String ns=prompt("Doubt # to delete:");
                    try{
                        Doubt d=sorted.get(Integer.parseInt(ns)-1);
                        if(!uid.equals(d.ownerUid)&&!"Faculty".equals(userRole)){
                            System.out.println(re("  You can only delete your own doubts.")); pressEnter(); continue;
                        }
                        if(confirm("Delete \""+d.text.substring(0,Math.min(40,d.text.length()))+"\"?")){
                            boolean ok=fsDelete("doubts/"+d.id);
                            if(ok){doubts.remove(d);System.out.println(gr("  [OK] Deleted."));}
                            else System.out.println(re("  [DB] Failed."));
                        }
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                case "F" -> {
                    String sub=prompt("Subject name (partial ok):");
                    List<Doubt> found=doubts.stream().filter(d->d.subject!=null&&
                        d.subject.toLowerCase().contains(sub.toLowerCase())).collect(Collectors.toList());
                    clear(); System.out.println("\n  "+b("Doubts matching \""+sub+"\":")+" ("+found.size()+" found)\n");
                    if(found.isEmpty()) System.out.println(re("  None found."));
                    else for(int i=0;i<found.size();i++)
                        System.out.println("  "+(i+1)+". ["+found.get(i).status+"] "+found.get(i).text);
                    pressEnter();
                }
                default -> {System.out.println(re("  Invalid.")); pressEnter();}
            }
        }
    }

    // ------------------------------------------------------------------
    //  3. ATTENDANCE
    // ------------------------------------------------------------------
    static void viewAttendance() {
        while (true) {
            clear();
            System.out.println("\n  "+box("ATTENDANCE TRACKER [Firestore]", GREEN)+"\n");
            int tC=subjects.stream().mapToInt(s->s.total).sum();
            int tA=subjects.stream().mapToInt(s->s.attended).sum();
            int ov=tC>0?(int)Math.round(tA*100.0/tC):0;
            String oCol=ov>=85?GREEN:ov>=80?YELLOW:RED;
            System.out.printf("  %-3s %-22s %-12s %-7s %s%n","#","Subject","Attended","Pct","Status");
            System.out.println("  "+hr('-'));
            for(int i=0;i<subjects.size();i++){
                Subject s=subjects.get(i); int p=attPct(s); int need=classesNeeded(s);
                String pCol=p>=85?GREEN:p>=80?YELLOW:RED;
                String warn=need>0?ye(" ! Need "+need+" more"):"";
                System.out.printf("  %s %-22s %-12s %s%-7s%s %s%s%n",
                    cy(pad(String.valueOf(i+1),2)),pad(s.name,22),
                    dm(s.attended+"/"+s.total),pCol,p+"%",RESET,attLabel(p),warn);
                for(String[] meta:LTPS_META){
                    LTPS v=s.ltps.get(meta[0]);
                    if(v==null||v.total==0) continue;
                    int pct=(int)Math.round(v.attended*100.0/v.total);
                    String pc=pct>=85?GREEN:pct>=80?YELLOW:RED;
                    System.out.printf("        %s %s%d%%%s%n",
                        dm(meta[2]+" "+meta[1]+": "+v.attended+"/"+v.total),pc,pct,RESET);
                }
            }
            System.out.println("  "+hr('-'));
            System.out.printf("  Overall: %s%s%d%%%s  (%d/%d)%n",oCol,BOLD,ov,RESET,tA,tC);
            System.out.println("\n  "+cy("A")+" Add   "+cy("E")+" Edit   "+cy("D")+" Delete   "+cy("0")+" Back\n");
            String choice=prompt("-> Action:").toUpperCase();
            if(choice.equals("0")) return;
            switch(choice){
                case "A" -> {
                    String name=prompt("Subject name:");
                    if(name.isEmpty()){System.out.println(re("  Empty."));pressEnter();continue;}
                    Subject ns=new Subject("s_"+System.currentTimeMillis(),name,0,0,System.currentTimeMillis());
                    int total=0,attended=0;
                    for(String[] meta:LTPS_META){
                        int cond; try{cond=Integer.parseInt(prompt(meta[2]+" "+meta[1]+" -- Conducted (0 skip):"));}catch(Exception e){cond=0;}
                        if(cond==0) continue;
                        int att; try{att=Math.min(Integer.parseInt(prompt(meta[2]+" "+meta[1]+" -- Attended:")),cond);}catch(Exception e){att=0;}
                        ns.ltps.put(meta[0],new LTPS(cond,att)); total+=cond; attended+=att;
                    }
                    ns.total=total; ns.attended=attended;
                    boolean ok=saveSubject(ns);
                    if(ok){subjects.add(ns);System.out.println(gr("  [OK] \""+name+"\" saved to Firestore!"));}
                    else System.out.println(re("  [DB] Save failed."));
                    pressEnter();
                }
                case "E" -> {
                    String ns=prompt("Subject # to edit:");
                    try{
                        Subject s=subjects.get(Integer.parseInt(ns)-1);
                        System.out.println("\n  "+b("Editing: ")+s.name);
                        int total=0,attended=0;
                        for(String[] meta:LTPS_META){
                            LTPS cur=s.ltps.getOrDefault(meta[0],new LTPS(0,0));
                            int cond; try{cond=Integer.parseInt(prompt(meta[2]+" "+meta[1]+" ["+cur.total+"]:"));}catch(Exception e){cond=cur.total;}
                            int att;  try{att=Math.min(Integer.parseInt(prompt(meta[2]+" "+meta[1]+" att ["+cur.attended+"]:")),cond);}catch(Exception e){att=cur.attended;}
                            s.ltps.put(meta[0],new LTPS(cond,att)); total+=cond; attended+=att;
                        }
                        s.total=total; s.attended=attended;
                        boolean ok=saveSubject(s);
                        System.out.println(ok?gr("  [OK] Saved!"):re("  [DB] Failed."));
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                case "D" -> {
                    String ns=prompt("Subject # to delete:");
                    try{
                        int idx=Integer.parseInt(ns)-1; Subject s=subjects.get(idx);
                        if(confirm("Delete \""+s.name+"\"?")){
                            boolean ok=fsDelete("users/"+uid+"/subjects/"+s.id);
                            if(ok){subjects.remove(idx);System.out.println(gr("  [OK] Deleted."));}
                            else System.out.println(re("  [DB] Failed."));
                        }
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                default -> {System.out.println(re("  Invalid.")); pressEnter();}
            }
        }
    }

    // ------------------------------------------------------------------
    //  4. TIMETABLE
    // ------------------------------------------------------------------
    static void viewTimetable() {
        while (true) {
            clear();
            System.out.println("\n  "+box("TIMETABLE -- Weekly Schedule [Firestore]", MAGENTA)+"\n");
            System.out.println("  "+dm("Color: ")+gr("Safe >=85%")+"  "+ye("Borderline 80-84%")+"  "+re("At Risk <80%")+"\n");
            int cellW=11;
            System.out.print("  "+pad("Day",5)+" | ");
            for(String p:PERIODS) System.out.print(cy(pad(p,cellW))+" ");
            System.out.println("\n  "+"-".repeat(5)+"-+-"+"-".repeat((cellW+1)*PERIODS.length));
            for(String day:DAYS){
                System.out.print("  "+b(pad(day,5))+" | ");
                for(int pi=0;pi<PERIODS.length;pi++){
                    String val=timetable.get(day+"_"+pi);
                    if(val==null){System.out.print(dm(pad("-",cellW))+" ");continue;}
                    String[] parts=val.split("\\|\\|"); String subName=parts[0];
                    String ltpsKey=parts.length>1?parts[1]:"";
                    Subject sub=subjects.stream().filter(s->s.name.equals(subName)).findFirst().orElse(null);
                    int p=sub!=null?attPct(sub):0;
                    String col=p>=85?GREEN:p>=80?YELLOW:p>0?RED:GREY;
                    String cell=pad(subName.substring(0,Math.min(6,subName.length()))+" "+ltpsKey,cellW);
                    System.out.print(col+cell+RESET+" ");
                }
                System.out.println();
            }
            System.out.println("\n  "+cy("A")+" Assign   "+cy("C")+" Clear   "+cy("0")+" Back\n");
            String choice=prompt("-> Action:").toUpperCase();
            if(choice.equals("0")) return;
            if(choice.equals("A")||choice.equals("C")){
                String raw=prompt("Day (Mon/Tue/Wed/Thu/Fri/Sat):").trim();
                String dayF=raw.length()>=3?raw.substring(0,3):raw; final String df=dayF;
                int dayIdx=IntStream.range(0,DAYS.length).filter(i->DAYS[i].equalsIgnoreCase(df)).findFirst().orElse(-1);
                if(dayIdx<0){System.out.println(re("  Invalid day."));pressEnter();continue;}
                int pi; try{pi=Integer.parseInt(prompt("Period # (1-8):"))-1;}catch(Exception e){System.out.println(re("  Invalid."));pressEnter();continue;}
                if(pi<0||pi>7){System.out.println(re("  Invalid period."));pressEnter();continue;}
                String key=DAYS[dayIdx]+"_"+pi;
                if(choice.equals("C")){
                    timetable.remove(key); saveTimetable(); System.out.println(gr("  [OK] Cleared."));
                }else{
                    System.out.print("  Subjects: ");
                    for(int i=0;i<subjects.size();i++) System.out.print(cy(String.valueOf(i+1))+" "+subjects.get(i).name+"  ");
                    System.out.println();
                    int sn; try{sn=Integer.parseInt(prompt("Subject #:"))-1;}catch(Exception e){System.out.println(re("  Invalid."));pressEnter();continue;}
                    if(sn<0||sn>=subjects.size()){System.out.println(re("  Invalid."));pressEnter();continue;}
                    String ltpsKey=prompt("LTPS type (L/T/P/S):").toUpperCase();
                    timetable.put(key,subjects.get(sn).name+"||"+ltpsKey);
                    saveTimetable(); System.out.println(gr("  [OK] Assigned & saved."));
                }
            }
            pressEnter();
        }
    }

    // ------------------------------------------------------------------
    //  5. HOLIDAY SIMULATOR
    // ------------------------------------------------------------------
    static void viewSimulation() {
        clear();
        System.out.println("\n  "+box("HOLIDAY SIMULATOR", YELLOW)+"\n");
        System.out.println("  "+dm("See what happens to your attendance if you skip a day.\n"));
        System.out.print("  Days: ");
        for(int i=0;i<DAYS.length;i++) System.out.print(cy(String.valueOf(i+1))+" "+DAYS[i]+"   ");
        System.out.println();
        int dayN; try{dayN=Integer.parseInt(prompt("Select day #:"))-1;}catch(Exception e){System.out.println(re("  Invalid."));pressEnter();return;}
        if(dayN<0||dayN>=DAYS.length){System.out.println(re("  Invalid."));pressEnter();return;}
        String day=DAYS[dayN];
        Map<String,Integer> slots=getAffectedSlots(day);
        System.out.println("\n  "+b("Impact of skipping "+day+":\n"));
        if(slots.isEmpty()) System.out.println("  "+gr("[OK] No classes on "+day+". Safe!"));
        else{
            System.out.printf("  %-22s %-10s %-10s %-8s %s%n","Subject","Before","After","Delta","Status");
            System.out.println("  "+hr('-'));
            for(Subject s:subjects){
                int n=slots.getOrDefault(s.name,0); if(n==0) continue;
                int before=attPct(s); int after=(int)Math.round(s.attended*100.0/(s.total+n));
                int delta=after-before; String aCol=after>=85?GREEN:after>=80?YELLOW:RED;
                System.out.printf("  %-22s %s%-10s%s %s%-10s%s %s%-8s%s %s%n",
                    pad(s.name,22),GREEN,before+"%",RESET,aCol,after+"%",RESET,RED,delta+"%",RESET,attLabel(after));
            }
        }
        System.out.println("\n  "+hr()); System.out.println("  "+b("RECOVERY PLANNER")); System.out.println("  "+hr());
        for(Subject s:subjects){
            int need=classesNeeded(s);
            System.out.println("  "+pad(s.name,22)+" "+(need>0?ye("Need "+need+" classes"):gr("[OK] Safe at "+attPct(s)+"%")));
        }
        System.out.println(); pressEnter();
    }

    // ------------------------------------------------------------------
    //  6. SKILL EXCHANGE
    // ------------------------------------------------------------------
    static void viewSkills() {
        while (true) {
            clear();
            System.out.println("\n  "+box("SKILL EXCHANGE  [Live Firestore]", CYAN)+"\n");
            Set<String> allTags=skills.stream().flatMap(s->s.tags.stream()).collect(Collectors.toCollection(LinkedHashSet::new));
            for(int i=0;i<skills.size();i++){
                Skill s=skills.get(i);
                String tl="offer".equals(s.type)?gr("[Offering]"):ye("[Requesting]");
                System.out.println("  "+cy((i+1)+".")+" "+b(s.name)+"  "+tl+"  "+dm("by "+s.user+" | "+s.role));
                if(s.desc!=null&&!s.desc.isEmpty())  System.out.println("     "+dm(s.desc));
                if(s.avail!=null&&!s.avail.isEmpty()) System.out.println("     "+dm("Avail: "+s.avail));
                System.out.println("     "+s.tags.stream().map(t->bl("["+t+"]")).collect(Collectors.joining(" ")));
                System.out.println();
            }
            System.out.println("  "+hr());
            System.out.println("  "+cy("O")+" Offer   "+cy("R")+" Request   "+cy("C")+" Connect   "+cy("F")+" Filter   "+cy("D")+" Delete   "+cy("0")+" Back\n");
            String choice=prompt("-> Action:").toUpperCase();
            if(choice.equals("0")) return;
            switch(choice){
                case "O","R" -> {
                    String type=choice.equals("O")?"offer":"request";
                    String name=prompt("Skill/Subject name:");
                    if(name.isEmpty()){System.out.println(re("  Empty."));pressEnter();continue;}
                    String desc=prompt("Description:"); String avail=prompt("Availability:");
                    String tagIn=prompt("Tags (comma separated):");
                    List<String> tags=Arrays.stream(tagIn.split(",")).map(String::trim).filter(t->!t.isEmpty()).collect(Collectors.toList());
                    String newId=addSkill(name,type,desc,avail,tags);
                    if(newId!=null){
                        Skill ns=new Skill(); ns.id=newId; ns.name=name; ns.type=type;
                        ns.user=userName; ns.role=userRole; ns.ownerUid=uid;
                        ns.desc=desc; ns.avail=avail; ns.tags=tags; ns.createdAt=System.currentTimeMillis();
                        skills.add(0,ns); System.out.println(gr("  [OK] Listed!"));
                    }else System.out.println(re("  [DB] Failed."));
                    pressEnter();
                }
                case "C" -> {
                    String ns=prompt("Skill # to connect:");
                    try{
                        Skill s=skills.get(Integer.parseInt(ns)-1);
                        String msg=prompt("Your message:"); String contact=prompt("Your contact (WhatsApp/Email):");
                        String body="For: \""+s.name+"\"\n"+msg+"\nContact: "+(contact.isEmpty()?"Not provided":contact);
                        addInbox(uid,"connect_sent","Connect request sent to "+s.user,body,s.user);
                        if(s.ownerUid!=null&&!s.ownerUid.equals(uid))
                            addInbox(s.ownerUid,"connect_received",userName+" wants to connect about "+s.name,body,userName);
                        System.out.println(gr("  [OK] Request sent! (See Inbox)"));
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                case "F" -> {
                    System.out.println("  Tags: "+allTags.stream().map(t->bl("["+t+"]")).collect(Collectors.joining(" ")));
                    String tag=prompt("Tag:");
                    List<Skill> found=skills.stream().filter(s->s.tags.contains(tag.toLowerCase())).collect(Collectors.toList());
                    System.out.println("\n  "+b("Skills tagged ["+tag+"]:"));
                    if(found.isEmpty()) System.out.println(re("  None."));
                    else for(int i=0;i<found.size();i++)
                        System.out.println("  "+(i+1)+". "+found.get(i).name+"  "+dm("by "+found.get(i).user));
                    pressEnter();
                }
                case "D" -> {
                    String ns=prompt("Skill # to delete:");
                    try{
                        int idx=Integer.parseInt(ns)-1; Skill s=skills.get(idx);
                        if(!uid.equals(s.ownerUid)){System.out.println(re("  You can only delete your own listings."));pressEnter();continue;}
                        if(confirm("Delete \""+s.name+"\"?")){
                            boolean ok=fsDelete("skills/"+s.id);
                            if(ok){skills.remove(idx);System.out.println(gr("  [OK] Deleted."));}
                            else System.out.println(re("  [DB] Failed."));
                        }
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                default -> {System.out.println(re("  Invalid.")); pressEnter();}
            }
        }
    }

    // ------------------------------------------------------------------
    //  7. MARKETPLACE
    // ------------------------------------------------------------------
    static void viewMarketplace() {
        while (true) {
            clear();
            System.out.println("\n  "+box("MARKETPLACE  [Live Firestore]", MAGENTA)+"\n");
            System.out.println("  Filter -- "+cy("1")+" All   "+cy("2")+" Notes   "+cy("3")+" Books   "+cy("4")+" By subject");
            String fChoice=prompt("Filter:");
            List<MarketItem> filtered=market.stream()
                .filter(m->!fChoice.equals("2")||"notes".equals(m.cat))
                .filter(m->!fChoice.equals("3")||"book".equals(m.cat))
                .collect(Collectors.toList());
            if(fChoice.equals("4")){
                String sub=prompt("Subject name:");
                filtered=filtered.stream().filter(m->m.subject!=null&&m.subject.toLowerCase().contains(sub.toLowerCase())).collect(Collectors.toList());
            }
            filtered.sort(Comparator.comparingInt(m->m.price));
            System.out.println();
            System.out.printf("  %-4s %-28s %-8s %-20s %-8s %s%n","#","Title","Cat","Subject","Price","Seller");
            System.out.println("  "+hr('-'));
            for(int i=0;i<filtered.size();i++){
                MarketItem m=filtered.get(i);
                String catL="notes".equals(m.cat)?bl("[Notes]"):mg("[Book] ");
                System.out.printf("  %s %-28s %s  %s %-8s %s%n",
                    cy(pad(String.valueOf(i+1),3)),pad(m.title,28),catL,
                    dm(pad(m.subject==null?"-":m.subject,20)),gr("Rs."+m.price),dm(m.seller));
                if(m.desc!=null&&!m.desc.isEmpty())
                    System.out.println("       "+dm(m.desc.substring(0,Math.min(70,m.desc.length()))+(m.desc.length()>70?"...":"")));
            }
            if(filtered.isEmpty()) System.out.println("  "+dm("No items found."));
            System.out.println("\n  "+cy("L")+" List new   "+cy("B")+" Buy/Contact   "+cy("D")+" Delete   "+cy("0")+" Back\n");
            String choice=prompt("-> Action:").toUpperCase();
            if(choice.equals("0")) return;
            switch(choice){
                case "L" -> {
                    String title=prompt("Title:");
                    if(title.isEmpty()){System.out.println(re("  Empty."));pressEnter();continue;}
                    System.out.println("  Category: "+cy("1")+" Notes   "+cy("2")+" Book");
                    String cat=prompt("Category #:").equals("2")?"book":"notes";
                    String sub=prompt("Subject:"); String sem=prompt("Semester:");
                    int price; try{price=Integer.parseInt(prompt("Price (Rs.):"));}catch(Exception e){price=0;}
                    String cond="book".equals(cat)?prompt("Condition (New/Good/Used):"):"";
                    String desc=prompt("Description:");
                    String newId=addMarketItem(title,cat,sub,sem,price,cond,desc);
                    if(newId!=null){
                        MarketItem nm=new MarketItem(); nm.id=newId; nm.title=title; nm.cat=cat;
                        nm.subject=sub; nm.sem=sem; nm.price=price; nm.seller=userName;
                        nm.ownerUid=uid; nm.condition=cond; nm.desc=desc; nm.createdAt=System.currentTimeMillis();
                        market.add(0,nm); System.out.println(gr("  [OK] Listed!"));
                    }else System.out.println(re("  [DB] Failed."));
                    pressEnter();
                }
                case "B" -> {
                    String ns=prompt("Item # to contact:");
                    try{
                        MarketItem m=filtered.get(Integer.parseInt(ns)-1);
                        if(uid.equals(m.ownerUid)){System.out.println(ye("  That is your own listing!"));pressEnter();continue;}
                        String msg=prompt("Your message:"); String contact=prompt("Your contact (WhatsApp/Email):");
                        String offer=prompt("Offer price (Rs., Enter to skip):");
                        String body=(offer.isEmpty()?"At listed price: Rs."+m.price:"Offer: Rs."+offer+" (listed: Rs."+m.price+")")
                            +"\nMsg: "+msg+"\nContact: "+(contact.isEmpty()?"Not provided":contact);
                        addInbox(uid,"buy_sent","Inquiry sent to "+m.seller+" for \""+m.title+"\"",body,m.seller);
                        if(m.ownerUid!=null&&!m.ownerUid.equals(uid))
                            addInbox(m.ownerUid,"buy_received",userName+" wants to buy \""+m.title+"\"",body,userName);
                        System.out.println(gr("  [OK] Message sent! (Check Inbox)"));
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                case "D" -> {
                    String ns=prompt("Item # to delete:");
                    try{
                        MarketItem m=filtered.get(Integer.parseInt(ns)-1);
                        if(!uid.equals(m.ownerUid)){System.out.println(re("  You can only delete your own listings."));pressEnter();continue;}
                        if(confirm("Delete \""+m.title+"\"?")){
                            boolean ok=fsDelete("market/"+m.id);
                            if(ok){market.remove(m);System.out.println(gr("  [OK] Deleted."));}
                            else System.out.println(re("  [DB] Failed."));
                        }
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                default -> {System.out.println(re("  Invalid.")); pressEnter();}
            }
        }
    }

    // ------------------------------------------------------------------
    //  8. INBOX
    // ------------------------------------------------------------------
    static void viewInbox() {
        while (true) {
            clear();
            long unread=inbox.stream().filter(n->!n.read).count();
            System.out.println("\n  "+box("INBOX -- Notifications & Messages", YELLOW)+"\n");
            if(inbox.isEmpty()) System.out.println("  "+dm("Inbox is empty."));
            else for(int i=0;i<inbox.size();i++){
                Notification n=inbox.get(i);
                String dot=n.read?dm("[ ]"):RED+BOLD+"[*]"+RESET;
                System.out.println("  "+dot+" "+cy((i+1)+".")+" "+BOLD+n.title+RESET+"  "+dm(timeAgo(n.ts)));
                String preview=n.body==null?"":n.body.split("\n")[0];
                if(preview.length()>60) preview=preview.substring(0,60)+"...";
                System.out.println("       "+dm(preview)); System.out.println();
            }
            if(unread>0) System.out.println("  "+re(b(unread+" unread messages")));
            System.out.println("  "+cy("R")+" Read full   "+cy("M")+" Mark all read   "+cy("D")+" Delete   "+cy("0")+" Back\n");
            String choice=prompt("-> Action:").toUpperCase();
            if(choice.equals("0")) return;
            switch(choice){
                case "R" -> {
                    String ns=prompt("Message # to read:");
                    try{
                        Notification msg=inbox.get(Integer.parseInt(ns)-1); clear();
                        System.out.println("\n  "+box("MESSAGE DETAIL",YELLOW)+"\n");
                        System.out.println("  "+b("Title: ")+msg.title);
                        System.out.println("  "+b("Time:  ")+timeAgo(msg.ts));
                        System.out.println("  "+b("Type:  ")+msg.type);
                        System.out.println("\n  "+b("Body:"));
                        if(msg.body!=null) for(String ln:msg.body.split("\n")) System.out.println("  "+ln);
                        if(!msg.read){
                            msg.read=true;
                            Map<String,Object> f=new LinkedHashMap<>(); f.put("read",true);
                            fsPatch("users/"+uid+"/inbox/"+msg.id,fsDoc(f));
                        }
                        System.out.println();
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                case "M" -> {
                    inbox.forEach(n->n.read=true);
                    inbox.forEach(n->{
                        Map<String,Object> f=new LinkedHashMap<>(); f.put("read",true);
                        fsPatch("users/"+uid+"/inbox/"+n.id,fsDoc(f));
                    });
                    System.out.println(gr("  [OK] All marked as read.")); pressEnter();
                }
                case "D" -> {
                    String ns=prompt("Message # to delete:");
                    try{
                        Notification msg=inbox.get(Integer.parseInt(ns)-1);
                        String title=msg.title.length()>40?msg.title.substring(0,40):msg.title;
                        if(confirm("Delete \""+title+"\"?")){
                            boolean ok=fsDelete("users/"+uid+"/inbox/"+msg.id);
                            if(ok){inbox.remove(msg);System.out.println(gr("  [OK] Deleted."));}
                            else System.out.println(re("  [DB] Failed."));
                        }
                    }catch(Exception e){System.out.println(re("  Invalid."));}
                    pressEnter();
                }
                default -> {System.out.println(re("  Invalid.")); pressEnter();}
            }
        }
    }

    // ------------------------------------------------------------------
    //  MAIN
    // ------------------------------------------------------------------
    public static void main(String[] args) {
        splash();

        System.out.println("  "+dm("[Auth] Checking saved session..."));
        if (loadSession()) {
            System.out.println("  "+gr("[Auth] Resumed session as "+userName+" ("+userRole+")"));
            System.out.println("  "+dm("       Press Enter to continue or type 'login' to switch accounts."));
            System.out.print("  > ");
            String input = sc.nextLine().trim();
            if (input.equalsIgnoreCase("login")) { logout(); loginScreen(); }
        } else {
            loginScreen();
        }

        loadAllData();
        pressEnter();
        mainMenu();
    }
}
