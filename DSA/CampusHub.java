import java.util.*;
import java.util.stream.*;

// =================================================================
//  CampusHub -- Full Interactive Terminal App (Java Port)
//  Compile : javac CampusHub.java
//  Run     : java CampusHub
//  No login required. All features accessible from the menu.
// =================================================================

public class CampusHub {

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

    static final int WIDE = 62;

    static String line(char ch) { return String.valueOf(ch).repeat(WIDE); }
    static String hr()          { return GREY + line('-') + RESET; }
    static String hr(char ch)   { return GREY + line(ch)  + RESET; }

    static String box(String title, String color) {
        String border = "=".repeat(WIDE);
        String top = color + BOLD + "+" + border + "+" + RESET;
        String mid = color + BOLD + "|  " + pad(title, WIDE - 2) + "|" + RESET;
        String bot = color + BOLD + "+" + border + "+" + RESET;
        return top + "\n" + mid + "\n" + bot;
    }

    static String pad(String s, int w) {
        if (s == null) s = "";
        if (s.length() > w) return s.substring(0, w);
        return String.format("%-" + w + "s", s);
    }

    // ------------------------------------------------------------------
    //  DATA MODELS
    // ------------------------------------------------------------------
    static class LTPS {
        int total, attended;
        LTPS(int t, int a) { total = t; attended = a; }
    }

    static class Subject {
        String id, name;
        int total, attended;
        Map<String, LTPS> ltps = new LinkedHashMap<>();
        Subject(String id, String name, int total, int attended) {
            this.id = id; this.name = name;
            this.total = total; this.attended = attended;
        }
    }

    static class Answer {
        String id, text, by, role;
        long ts;
        Answer(String id, String text, String by, String role) {
            this.id = id; this.text = text;
            this.by = by; this.role = role;
            this.ts = System.currentTimeMillis();
        }
    }

    static class Doubt {
        String id, text, subject, status, postedBy;
        int votes;
        Set<String> voters = new LinkedHashSet<>();
        List<Answer> answers = new ArrayList<>();
        long ts;
        Doubt(String id, String text, String subject) {
            this.id = id; this.text = text; this.subject = subject;
            this.status = "Pending"; this.postedBy = "anon";
            this.ts = System.currentTimeMillis();
        }
    }

    static class Skill {
        String id, name, type, user, role, desc, avail;
        List<String> tags = new ArrayList<>();
        Skill(String id, String name, String type, String user, String role,
              List<String> tags, String desc, String avail) {
            this.id = id; this.name = name; this.type = type;
            this.user = user; this.role = role; this.tags = tags;
            this.desc = desc; this.avail = avail;
        }
    }

    static class MarketItem {
        String id, title, cat, subject, sem, seller, condition, desc;
        int price;
        MarketItem(String id, String title, String cat, String subject,
                   String sem, int price, String seller, String condition, String desc) {
            this.id = id; this.title = title; this.cat = cat;
            this.subject = subject; this.sem = sem; this.price = price;
            this.seller = seller; this.condition = condition; this.desc = desc;
        }
    }

    static class Notification {
        String id, type, title, body, from;
        boolean read;
        long ts;
        Notification(String id, String type, String title, String body, String from, boolean read) {
            this.id = id; this.type = type; this.title = title;
            this.body = body; this.from = from; this.read = read;
            this.ts = System.currentTimeMillis();
        }
    }

    // ------------------------------------------------------------------
    //  DATA STORE
    // ------------------------------------------------------------------
    static final String USER_NAME = "Demo Student";
    static final String USER_ROLE = "Student";
    static final String USER_UID  = "u_demo";

    static List<Subject>       subjects  = new ArrayList<>();
    static List<Doubt>         doubts    = new ArrayList<>();
    static List<Skill>         skills    = new ArrayList<>();
    static List<MarketItem>    market    = new ArrayList<>();
    static List<Notification>  inbox     = new ArrayList<>();
    static Map<String, String> timetable = new HashMap<>();

    static final String[] DAYS    = {"Mon","Tue","Wed","Thu","Fri","Sat"};
    static final String[] PERIODS = {"P1","P2","P3","P4","P5","P6","P7","P8"};

    // LTPS_META: { key, label, short-label }
    static final String[][] LTPS_META = {
        {"L", "Lecture",   "[L]"},
        {"T", "Tutorial",  "[T]"},
        {"P", "Practical", "[P]"},
        {"S", "Skill",     "[S]"}
    };

    static Map<String, Integer> nextId = new HashMap<>();

    static String newId(String type) {
        nextId.merge(type, 10, Integer::sum);
        return type.charAt(0) + String.valueOf(nextId.get(type));
    }

    // ------------------------------------------------------------------
    //  UTILITY FUNCTIONS
    // ------------------------------------------------------------------
    static int attPct(Subject s) {
        return s.total > 0 ? (int) Math.round((s.attended * 100.0) / s.total) : 0;
    }

    static String attLabel(int p) {
        if (p >= 85) return gr("[Safe]");
        if (p >= 80) return ye("[Borderline]");
        return re("[At Risk]");
    }

    static int classesNeeded(Subject s) {
        if (attPct(s) >= 85) return 0;
        return (int) Math.ceil((0.85 * s.total - s.attended) / 0.15);
    }

    static String timeAgo(long ts) {
        long d = (System.currentTimeMillis() - ts) / 1000;
        if (d < 60)    return "just now";
        if (d < 3600)  return (d / 60) + "m ago";
        if (d < 86400) return (d / 3600) + "h ago";
        return (d / 86400) + "d ago";
    }

    static Map<String, Integer> getAffectedSlots(String dayShort) {
        Map<String, Integer> map = new HashMap<>();
        for (int pi = 0; pi < PERIODS.length; pi++) {
            String val = timetable.get(dayShort + "_" + pi);
            if (val != null) {
                String name = val.split("\\|\\|")[0];
                map.merge(name, 1, Integer::sum);
            }
        }
        return map;
    }

    static String buildBar(int pct, int width) {
        int filled = (int) Math.round((pct / 100.0) * width);
        String color = pct >= 85 ? GREEN : pct >= 80 ? YELLOW : RED;
        return color + "#".repeat(filled) + GREY + ".".repeat(width - filled) + RESET;
    }

    // ------------------------------------------------------------------
    //  SEED DATA
    // ------------------------------------------------------------------
    static void seedData() {
        Subject s1 = new Subject("s1", "Data Structures", 52, 48);
        s1.ltps.put("L", new LTPS(30, 28)); s1.ltps.put("T", new LTPS(10, 9));
        s1.ltps.put("P", new LTPS(8,  7));  s1.ltps.put("S", new LTPS(4,  4));
        subjects.add(s1);

        Subject s2 = new Subject("s2", "Algorithms", 38, 29);
        s2.ltps.put("L", new LTPS(28, 20)); s2.ltps.put("T", new LTPS(8, 7));
        s2.ltps.put("P", new LTPS(0,  0));  s2.ltps.put("S", new LTPS(2, 2));
        subjects.add(s2);

        Subject s3 = new Subject("s3", "OS", 40, 35);
        s3.ltps.put("L", new LTPS(28, 25)); s3.ltps.put("T", new LTPS(8, 7));
        s3.ltps.put("P", new LTPS(4,  3));
        subjects.add(s3);

        Subject s4 = new Subject("s4", "Maths", 40, 36);
        s4.ltps.put("L", new LTPS(30, 28)); s4.ltps.put("T", new LTPS(10, 8));
        subjects.add(s4);

        Subject s5 = new Subject("s5", "Physics", 30, 22);
        s5.ltps.put("L", new LTPS(20, 14)); s5.ltps.put("P", new LTPS(10, 8));
        subjects.add(s5);

        Doubt d1 = new Doubt("d1", "What is recursion?", "Data Structures");
        d1.votes = 5; d1.voters.addAll(Arrays.asList("u1", "u2"));
        d1.ts = System.currentTimeMillis() - 3600000L;
        doubts.add(d1);

        Doubt d2 = new Doubt("d2", "Explain virtual memory.", "OS");
        d2.votes = 3; d2.voters.add("u1"); d2.status = "Answered";
        d2.answers.add(new Answer("a1",
            "Virtual memory gives processes the illusion of a large contiguous address space.",
            "Alice", "Faculty"));
        d2.ts = System.currentTimeMillis() - 7200000L;
        doubts.add(d2);

        Doubt d3 = new Doubt("d3", "Newton's laws explained?", "Physics");
        d3.votes = 1; d3.ts = System.currentTimeMillis() - 600000L;
        doubts.add(d3);

        Doubt d4 = new Doubt("d4", "Fourier series basics?", "Maths");
        d4.votes = 7; d4.voters.add("u3");
        d4.ts = System.currentTimeMillis() - 86400000L;
        doubts.add(d4);

        Doubt d5 = new Doubt("d5", "Time complexity of BFS?", "Algorithms");
        d5.votes = 4; d5.voters.addAll(Arrays.asList("u2", "u3"));
        d5.ts = System.currentTimeMillis() - 43200000L;
        doubts.add(d5);

        skills.add(new Skill("sk1", "Python Tutoring", "offer", "Alice", "Student",
            Arrays.asList("python", "coding"),
            "Can help with Python basics to OOP.", "Weekdays 4-6pm"));
        skills.add(new Skill("sk2", "ML Help Needed", "request", "Bob", "Student",
            Arrays.asList("ml", "ai"),
            "Looking for help on scikit-learn.", "Weekends"));
        skills.add(new Skill("sk3", "DSA Coaching", "offer", "Carol", "Faculty",
            Arrays.asList("dsa", "algorithms"),
            "Expert in DSA and competitive programming.", "Mon/Wed 5pm"));
        skills.add(new Skill("sk4", "React Tutoring", "offer", "Dave", "Student",
            Arrays.asList("react", "frontend"),
            "Can teach React hooks and state management.", "Tue/Thu 6pm"));

        market.add(new MarketItem("m1", "DSA Handwritten Notes", "notes",
            "Data Structures", "3rd Sem", 80, "Alice", null,
            "Complete notes covering all topics with diagrams."));
        market.add(new MarketItem("m2", "Physics Textbook", "book",
            "Physics", "2nd Sem", 200, "Bob", "Good",
            "HC Verma Vol 1, minor pencil marks on pg 45-60."));
        market.add(new MarketItem("m3", "Maths Notes", "notes",
            "Maths", "3rd Sem", 60, "Carol", null,
            "Fourier series, Laplace transforms, full syllabus."));
        market.add(new MarketItem("m4", "OS Reference Book", "book",
            "OS", "4th Sem", 150, "Dave", "New",
            "Galvin OS concepts, barely used."));

        Notification n1 = new Notification("n1", "connect_received",
            "Alice wants to connect",
            "Hi! I can help with DSA. When are you free?", "Alice", false);
        n1.ts = System.currentTimeMillis() - 60000L;
        inbox.add(n1);

        Notification n2 = new Notification("n2", "buy_received",
            "Bob wants to buy your notes",
            "Interested in your Maths notes! Is Rs.50 okay?", "Bob", true);
        n2.ts = System.currentTimeMillis() - 3600000L;
        inbox.add(n2);

        Notification n3 = new Notification("n3", "system",
            "Welcome to CampusHub",
            "Your campus companion is ready. Explore all features!", null, false);
        n3.ts = System.currentTimeMillis() - 86400000L;
        inbox.add(n3);

        timetable.put("Mon_0", "Data Structures||L"); timetable.put("Mon_1", "Maths||T");
        timetable.put("Mon_3", "OS||L");
        timetable.put("Tue_0", "Physics||P");          timetable.put("Tue_2", "Algorithms||L");
        timetable.put("Tue_4", "Data Structures||T");
        timetable.put("Wed_1", "Data Structures||P");  timetable.put("Wed_2", "Maths||L");
        timetable.put("Thu_0", "Maths||L");             timetable.put("Thu_3", "Algorithms||T");
        timetable.put("Thu_5", "OS||T");
        timetable.put("Fri_0", "Physics||L");           timetable.put("Fri_2", "OS||P");
        timetable.put("Fri_4", "Data Structures||S");

        nextId.put("subject", 10); nextId.put("doubt", 10);
        nextId.put("skill",   10); nextId.put("market", 10);
        nextId.put("inbox",   10);
    }

    // ------------------------------------------------------------------
    //  INPUT HELPERS
    // ------------------------------------------------------------------
    static final Scanner sc = new Scanner(System.in);

    static String prompt(String label) {
        System.out.print("  " + CYAN + label + RESET + " ");
        return sc.nextLine().trim();
    }

    static boolean confirm(String msg) {
        return prompt(msg + " (y/n):").equalsIgnoreCase("y");
    }

    static void pressEnter() {
        System.out.print("\n  " + DIM + "Press Enter to continue..." + RESET + " ");
        sc.nextLine();
    }

    static void clear() {
        System.out.print("\033[H\033[2J");
        System.out.flush();
    }

    // ------------------------------------------------------------------
    //  HEADER
    // ------------------------------------------------------------------
    static void printHeader() {
        long unread  = inbox.stream().filter(n -> !n.read).count();
        long pending = doubts.stream().filter(d -> d.status.equals("Pending")).count();
        System.out.println(BLUE + BOLD);
        System.out.println("  +============================================================+");
        System.out.println("  |   CAMPUSHUB  --  Terminal Edition                         |");
        System.out.println("  +============================================================+");
        System.out.println(RESET);
        System.out.printf("  User: %s (%s)   %s   %s%n",
            b(USER_NAME), cy(USER_ROLE),
            unread  > 0 ? re("[" + unread  + " unread]")        : dm("[0 unread]"),
            pending > 0 ? ye("[" + pending + " pending doubts]") : gr("[0 pending]"));
        System.out.println();
    }

    // ------------------------------------------------------------------
    //  SPLASH + MAIN MENU
    // ------------------------------------------------------------------
    static void splash() {
        clear();
        System.out.println(BLUE + BOLD);
        System.out.println("   ██████╗ █████╗ ███╗   ███╗██████╗ ██╗   ██╗███████╗");
        System.out.println("  ██╔════╝██╔══██╗████╗ ████║██╔══██╗██║   ██║██╔════╝");
        System.out.println("  ██║     ███████║██╔████╔██║██████╔╝██║   ██║███████╗");
        System.out.println("  ██║     ██╔══██║██║╚██╔╝██║██╔═══╝ ██║   ██║╚════██║");
        System.out.println("  ╚██████╗██║  ██║██║ ╚═╝ ██║██║     ╚██████╔╝███████║");
        System.out.println("  ╚═════╝╚═╝  ╚═╝╚═╝     ╚═╝╚═╝      ╚═════╝ ╚══════╝");
        System.out.println(RESET);
        System.out.println("        " + mg(b("H U B")) + "  " + dm("-- Your Academic Companion"));
        System.out.println("        " + dm("Terminal Edition | No login required\n"));
        System.out.println("  " + gr("Features:") +
            " Doubts, Attendance, Timetable, Skills, Marketplace, Inbox");
        System.out.println("  " + gr("DSA inside:") +
            " ArrayList, HashMap, HashSet, Sorting, Filtering, Streams");
        System.out.println();
        pressEnter();
    }

    static void mainMenu() {
        while (true) {
            clear();
            printHeader();
            System.out.println("  " + hr());
            System.out.println("  " + b("MAIN MENU"));
            System.out.println("  " + hr());

            String[][] items = {
                {"1", "Dashboard",      "Stats overview"},
                {"2", "Doubt Forum",    "Browse, post & answer doubts"},
                {"3", "Attendance",     "Track subject-wise attendance"},
                {"4", "Timetable",      "View weekly schedule"},
                {"5", "Holiday Sim",    "Check skip impact on attendance"},
                {"6", "Skill Exchange", "Offer or request peer help"},
                {"7", "Marketplace",    "Buy & sell notes and books"},
                {"8", "Inbox",          "Notifications & messages"},
                {"0", "Exit",           ""},
            };

            for (String[] item : items) {
                String num  = item[0].equals("0") ? re(item[0]) : cy(item[0]);
                String desc = item[2].isEmpty() ? "" : dm("  -- " + item[2]);
                System.out.println("  " + num + "  " + b(item[1]) + desc);
            }
            System.out.println();

            String choice = prompt("-> Choose option:");
            switch (choice) {
                case "1" -> viewDashboard();
                case "2" -> viewDoubts();
                case "3" -> viewAttendance();
                case "4" -> viewTimetable();
                case "5" -> viewSimulation();
                case "6" -> viewSkills();
                case "7" -> viewMarketplace();
                case "8" -> viewInbox();
                case "0" -> {
                    System.out.println("\n  " + gr("Goodbye! Keep attending classes!\n"));
                    System.exit(0);
                }
                default -> { System.out.println("  " + re("Invalid choice.")); pressEnter(); }
            }
        }
    }

    // ------------------------------------------------------------------
    //  1. DASHBOARD  -- reduce (aggregation), filter, slice
    // ------------------------------------------------------------------
    static void viewDashboard() {
        clear();
        System.out.println("\n  " + box("DASHBOARD -- Overview", BLUE) + "\n");

        int totalC  = subjects.stream().mapToInt(s -> s.total).sum();
        int totalA  = subjects.stream().mapToInt(s -> s.attended).sum();
        int overall = totalC > 0 ? (int) Math.round(totalA * 100.0 / totalC) : 0;
        String oCol = overall >= 85 ? GREEN : overall >= 80 ? YELLOW : RED;

        long pendD  = doubts.stream().filter(d -> d.status.equals("Pending")).count();
        long unread = inbox.stream().filter(n -> !n.read).count();

        System.out.println("  " + hr());
        System.out.println("  " + b("QUICK STATS"));
        System.out.println("  " + hr());
        System.out.printf("  Overall Attendance : %s%s%d%%%s  (%d/%d classes)%n",
            oCol, BOLD, overall, RESET, totalA, totalC);
        System.out.printf("  Pending Doubts     : %s%n", ye(b(String.valueOf(pendD))));
        System.out.printf("  Skills Listed      : %s%n", cy(b(String.valueOf(skills.size()))));
        System.out.printf("  Marketplace Items  : %s%n", mg(b(String.valueOf(market.size()))));
        System.out.printf("  Unread Inbox       : %s%n",
            unread > 0 ? re(b(String.valueOf(unread))) : gr(b("0")));

        List<Subject> atRisk = subjects.stream()
            .filter(s -> attPct(s) < 85).collect(Collectors.toList());
        System.out.println("\n  " + hr());
        if (atRisk.isEmpty()) {
            System.out.println("  " + gr("[OK] All subjects above 85% -- you are safe!"));
        } else {
            System.out.println("  " + b("WARNING -- ATTENDANCE ALERTS"));
            System.out.println("  " + hr());
            for (Subject s : atRisk) {
                int p = attPct(s); int need = classesNeeded(s);
                System.out.printf("  %s %s %s -- Need %s to reach 85%%%n",
                    re("[!]"), b(pad(s.name, 20)), re(p + "%"), ye(need + " more classes"));
            }
        }

        System.out.println("\n  " + hr());
        System.out.println("  " + b("LATEST DOUBTS (top 3)"));
        System.out.println("  " + hr());
        doubts.stream().limit(3).forEach(d -> {
            String sc2 = d.status.equals("Answered") ? GREEN : YELLOW;
            System.out.printf("  - %s  %s[%s]%s  votes:%s%n",
                d.text, sc2, d.status, RESET, dm(String.valueOf(d.votes)));
        });

        System.out.println();
        pressEnter();
    }

    // ------------------------------------------------------------------
    //  2. DOUBT FORUM  -- sorting, filter, linear search, Set (votes)
    // ------------------------------------------------------------------
    static void viewDoubts() {
        while (true) {
            clear();
            System.out.println("\n  " + box("DOUBT FORUM", CYAN) + "\n");

            // Sort: unanswered first -> votes desc  (DSA: custom Comparator)
            List<Doubt> sorted = doubts.stream()
                .sorted(Comparator
                    .comparingInt((Doubt d) -> d.answers.isEmpty() ? 0 : 1)
                    .thenComparingInt((Doubt d) -> -d.votes))
                .collect(Collectors.toList());

            System.out.printf("  %-4s %-33s %-19s %-13s %s%n",
                "#", "Doubt", "Subject", "Status", "Votes");
            System.out.println("  " + hr('-'));
            for (int i = 0; i < sorted.size(); i++) {
                Doubt d = sorted.get(i);
                String sc2 = d.status.equals("Answered") ? GREEN :
                             d.status.equals("Explained in Class") ? CYAN : YELLOW;
                String ans = d.answers.isEmpty() ? "" : gr(" [ans]");
                System.out.printf("  %s %-33s %s %-13s%s  %s%s%n",
                    cy(pad(String.valueOf(i + 1), 3)),
                    pad(d.text, 33),
                    dm(pad(d.subject == null ? "-" : d.subject, 18)),
                    sc2 + pad(d.status, 13) + RESET, "",
                    ye("^" + d.votes), ans);
            }

            System.out.println();
            System.out.println("  " + cy("P") + " Post    " + cy("V") + " Vote    " +
                               cy("A") + " Answer  " + cy("R") + " Read");
            System.out.println("  " + cy("S") + " Status  " + cy("D") + " Delete  " +
                               cy("F") + " Filter  " + cy("0") + " Back");
            System.out.println();

            String choice = prompt("-> Action:").toUpperCase();
            if (choice.equals("0")) return;

            switch (choice) {
                case "P" -> {
                    System.out.println("\n  " + b("Post New Doubt (Anonymous)"));
                    String text = prompt("Question:");
                    if (text.isEmpty()) { System.out.println(re("  Empty doubt.")); pressEnter(); continue; }
                    System.out.print("  Subjects: ");
                    for (int i = 0; i < subjects.size(); i++)
                        System.out.print(cy(String.valueOf(i + 1)) + " " + subjects.get(i).name + "  ");
                    System.out.println();
                    String sc2 = prompt("Subject # (or Enter to skip):");
                    String sub = "";
                    try { sub = subjects.get(Integer.parseInt(sc2) - 1).name; } catch (Exception ignored) {}
                    Doubt nd = new Doubt(newId("doubt"), text, sub);
                    doubts.add(0, nd);
                    System.out.println(gr("  [OK] Doubt posted anonymously!"));
                    pressEnter();
                }
                case "V" -> {
                    // Toggle vote -- uses HashSet for deduplication  (DSA: Set)
                    String ns = prompt("Doubt # to vote:");
                    try {
                        Doubt d = sorted.get(Integer.parseInt(ns) - 1);
                        if (d.voters.contains(USER_UID)) {
                            d.voters.remove(USER_UID); d.votes--;
                            System.out.println(ye("  [v] Vote removed."));
                        } else {
                            d.voters.add(USER_UID); d.votes++;
                            System.out.println(gr("  [^] Voted!"));
                        }
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                case "R" -> {
                    String ns = prompt("Doubt # to read:");
                    try {
                        Doubt d = sorted.get(Integer.parseInt(ns) - 1);
                        clear();
                        System.out.println("\n  " + box("DOUBT DETAILS", CYAN) + "\n");
                        System.out.println("  " + b("Question:") + " " + d.text);
                        System.out.printf("  Subject: %s   Status: %s   Votes: %s%n",
                            cy(d.subject == null ? "-" : d.subject),
                            d.status.equals("Answered") ? gr(d.status) : ye(d.status),
                            ye("^" + d.votes));
                        System.out.println("  Posted:  " + dm(timeAgo(d.ts)));
                        if (!d.answers.isEmpty()) {
                            System.out.println("\n  " + hr() + "\n  " + b("ANSWERS") + "\n  " + hr());
                            for (Answer a : d.answers) {
                                String badge = a.role.equals("Faculty") ? ye("[Faculty]") : bl("[Student]");
                                System.out.println("\n  " + badge + " " + b(a.by) + "  " + dm(timeAgo(a.ts)));
                                System.out.println("  " + a.text);
                            }
                        } else {
                            System.out.println("\n  " + dm("No answers yet."));
                        }
                        System.out.println();
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                case "A" -> {
                    String ns = prompt("Doubt # to answer:");
                    try {
                        Doubt d = sorted.get(Integer.parseInt(ns) - 1);
                        System.out.println("\n  Answering: " + b(d.text));
                        String text = prompt("Your answer:");
                        if (text.isEmpty()) { System.out.println(re("  Empty.")); pressEnter(); continue; }
                        d.answers.add(new Answer(newId("doubt") + "a", text, USER_NAME, USER_ROLE));
                        d.status = "Answered";
                        System.out.println(gr("  [OK] Answer posted! Status -> Answered"));
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                case "S" -> {
                    String ns = prompt("Doubt # to update:");
                    try {
                        Doubt d = sorted.get(Integer.parseInt(ns) - 1);
                        System.out.println("  Statuses: " + cy("1") + " Pending   " +
                                           cy("2") + " Answered   " + cy("3") + " Explained in Class");
                        String st = prompt("New status #:");
                        Map<String, String> statusMap = new HashMap<>();
                        statusMap.put("1", "Pending");
                        statusMap.put("2", "Answered");
                        statusMap.put("3", "Explained in Class");
                        if (statusMap.containsKey(st)) {
                            d.status = statusMap.get(st);
                            System.out.println(gr("  [OK] Status -> " + d.status));
                        } else System.out.println(re("  Invalid."));
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                case "D" -> {
                    String ns = prompt("Doubt # to delete:");
                    try {
                        Doubt d = sorted.get(Integer.parseInt(ns) - 1);
                        String preview = d.text.substring(0, Math.min(40, d.text.length()));
                        if (confirm("Delete \"" + preview + "\"?")) {
                            doubts.remove(d);
                            System.out.println(gr("  [OK] Deleted."));
                        }
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                case "F" -> {
                    String sub = prompt("Subject name (partial ok):");
                    List<Doubt> found = doubts.stream()
                        .filter(d -> d.subject != null &&
                                     d.subject.toLowerCase().contains(sub.toLowerCase()))
                        .collect(Collectors.toList());
                    clear();
                    System.out.println("\n  " + b("Doubts matching \"" + sub + "\":") +
                                       " (" + found.size() + " found)\n");
                    if (found.isEmpty()) System.out.println(re("  None found."));
                    else for (int i = 0; i < found.size(); i++)
                        System.out.println("  " + (i + 1) + ". [" +
                            found.get(i).status + "] " + found.get(i).text);
                    pressEnter();
                }
                default -> { System.out.println(re("  Invalid.")); pressEnter(); }
            }
        }
    }

    // ------------------------------------------------------------------
    //  3. ATTENDANCE TRACKER  -- reduce, map, greedy, LTPS breakdown
    // ------------------------------------------------------------------
    static void viewAttendance() {
        while (true) {
            clear();
            System.out.println("\n  " + box("ATTENDANCE TRACKER", GREEN) + "\n");

            int totalC  = subjects.stream().mapToInt(s -> s.total).sum();
            int totalA  = subjects.stream().mapToInt(s -> s.attended).sum();
            int overall = totalC > 0 ? (int) Math.round(totalA * 100.0 / totalC) : 0;
            String oCol = overall >= 85 ? GREEN : overall >= 80 ? YELLOW : RED;

            System.out.printf("  %-3s %-22s %-12s %-7s %s%n",
                "#", "Subject", "Attended", "Pct", "Status");
            System.out.println("  " + hr('-'));

            for (int i = 0; i < subjects.size(); i++) {
                Subject s = subjects.get(i);
                int p    = attPct(s);
                int need = classesNeeded(s);
                String pCol = p >= 85 ? GREEN : p >= 80 ? YELLOW : RED;
                String warn = need > 0 ? ye(" ! Need " + need + " more") : "";
                System.out.printf("  %s %-22s %-12s %s%-7s%s %s%s%n",
                    cy(pad(String.valueOf(i + 1), 2)), pad(s.name, 22),
                    dm(s.attended + "/" + s.total), pCol, p + "%", RESET,
                    attLabel(p), warn);

                // LTPS breakdown  (DSA: iterate over LinkedHashMap)
                for (String[] meta : LTPS_META) {
                    LTPS v = s.ltps.get(meta[0]);
                    if (v == null || v.total == 0) continue;
                    int pct = (int) Math.round(v.attended * 100.0 / v.total);
                    String pc = pct >= 85 ? GREEN : pct >= 80 ? YELLOW : RED;
                    System.out.printf("        %s %s%d%%%s%n",
                        dm(meta[2] + " " + meta[1] + ": " + v.attended + "/" + v.total),
                        pc, pct, RESET);
                }
            }

            System.out.println("  " + hr('-'));
            System.out.printf("  Overall: %s%s%d%%%s  (%d/%d)%n",
                oCol, BOLD, overall, RESET, totalA, totalC);

            System.out.println("\n  " + cy("A") + " Add subject   " +
                               cy("E") + " Edit attendance   " +
                               cy("D") + " Delete subject   " + cy("0") + " Back\n");
            String choice = prompt("-> Action:").toUpperCase();
            if (choice.equals("0")) return;

            switch (choice) {
                case "A" -> {
                    System.out.println("\n  " + b("Add New Subject"));
                    String name = prompt("Subject name:");
                    if (name.isEmpty()) { System.out.println(re("  Empty.")); pressEnter(); continue; }
                    Subject ns = new Subject(newId("subject"), name, 0, 0);
                    int total = 0, attended = 0;
                    for (String[] meta : LTPS_META) {
                        int cond;
                        try { cond = Integer.parseInt(
                            prompt(meta[2] + " " + meta[1] + " -- Conducted (0 to skip):")); }
                        catch (Exception e) { cond = 0; }
                        if (cond == 0) continue;
                        int att;
                        try { att = Math.min(Integer.parseInt(
                            prompt(meta[2] + " " + meta[1] + " -- Attended:")), cond); }
                        catch (Exception e) { att = 0; }
                        ns.ltps.put(meta[0], new LTPS(cond, att));
                        total += cond; attended += att;
                    }
                    ns.total = total; ns.attended = attended;
                    subjects.add(ns);
                    System.out.println(gr("  [OK] \"" + name + "\" added!"));
                    pressEnter();
                }
                case "E" -> {
                    String ns = prompt("Subject # to edit:");
                    try {
                        Subject s = subjects.get(Integer.parseInt(ns) - 1);
                        System.out.println("\n  " + b("Editing: ") + s.name);
                        int total = 0, attended = 0;
                        for (String[] meta : LTPS_META) {
                            LTPS cur = s.ltps.getOrDefault(meta[0], new LTPS(0, 0));
                            int cond;
                            try { cond = Integer.parseInt(prompt(
                                meta[2] + " " + meta[1] + " -- Conducted [" + cur.total + "]:")); }
                            catch (Exception e) { cond = cur.total; }
                            int att;
                            try { att = Math.min(Integer.parseInt(prompt(
                                meta[2] + " " + meta[1] + " -- Attended  [" + cur.attended + "]:")), cond); }
                            catch (Exception e) { att = cur.attended; }
                            s.ltps.put(meta[0], new LTPS(cond, att));
                            total += cond; attended += att;
                        }
                        s.total = total; s.attended = attended;
                        System.out.println(gr("  [OK] Updated!"));
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                case "D" -> {
                    String ns = prompt("Subject # to delete:");
                    try {
                        int idx = Integer.parseInt(ns) - 1;
                        Subject s = subjects.get(idx);
                        if (confirm("Delete \"" + s.name + "\"?")) {
                            subjects.remove(idx);
                            System.out.println(gr("  [OK] Deleted."));
                        }
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                default -> { System.out.println(re("  Invalid.")); pressEnter(); }
            }
        }
    }

    // ------------------------------------------------------------------
    //  4. TIMETABLE  -- 2D grid via HashMap, O(1) lookup by key
    // ------------------------------------------------------------------
    static void viewTimetable() {
        while (true) {
            clear();
            System.out.println("\n  " + box("TIMETABLE -- Weekly Schedule", MAGENTA) + "\n");
            System.out.println("  " + dm("Color: ") + gr("Safe >=85%") + "  " +
                               ye("Borderline 80-84%") + "  " + re("At Risk <80%") + "\n");

            int cellW = 11;
            System.out.print("  " + pad("Day", 5) + " | ");
            for (String p : PERIODS) System.out.print(cy(pad(p, cellW)) + " ");
            System.out.println("\n  " + "-".repeat(5) + "-+-" +
                               "-".repeat((cellW + 1) * PERIODS.length));

            for (String day : DAYS) {
                System.out.print("  " + b(pad(day, 5)) + " | ");
                for (int pi = 0; pi < PERIODS.length; pi++) {
                    String val = timetable.get(day + "_" + pi);
                    if (val == null) { System.out.print(dm(pad("-", cellW)) + " "); continue; }
                    String[] parts = val.split("\\|\\|");
                    String subName = parts[0];
                    String ltpsKey = parts.length > 1 ? parts[1] : "";
                    Subject sub = subjects.stream()
                        .filter(s -> s.name.equals(subName)).findFirst().orElse(null);
                    int p = sub != null ? attPct(sub) : 0;
                    String col = p >= 85 ? GREEN : p >= 80 ? YELLOW : p > 0 ? RED : GREY;
                    String cell = pad(subName.substring(0, Math.min(6, subName.length()))
                                      + " " + ltpsKey, cellW);
                    System.out.print(col + cell + RESET + " ");
                }
                System.out.println();
            }

            System.out.println("\n  " + cy("A") + " Assign slot   " +
                               cy("C") + " Clear slot   " + cy("0") + " Back\n");
            String choice = prompt("-> Action:").toUpperCase();
            if (choice.equals("0")) return;

            if (choice.equals("A") || choice.equals("C")) {
                String raw = prompt("Day (Mon/Tue/Wed/Thu/Fri/Sat):").trim();
                String dayFinal = raw.length() >= 3 ? raw.substring(0, 3) : raw;
                final String df = dayFinal;
                int dayIdx = IntStream.range(0, DAYS.length)
                    .filter(i -> DAYS[i].equalsIgnoreCase(df)).findFirst().orElse(-1);
                if (dayIdx < 0) { System.out.println(re("  Invalid day.")); pressEnter(); continue; }

                int pi;
                try { pi = Integer.parseInt(prompt("Period # (1-8):")) - 1; }
                catch (Exception e) { System.out.println(re("  Invalid.")); pressEnter(); continue; }
                if (pi < 0 || pi > 7) {
                    System.out.println(re("  Invalid period.")); pressEnter(); continue;
                }

                String key = DAYS[dayIdx] + "_" + pi;
                if (choice.equals("C")) {
                    timetable.remove(key);
                    System.out.println(gr("  [OK] Slot cleared."));
                } else {
                    System.out.print("  Subjects: ");
                    for (int i = 0; i < subjects.size(); i++)
                        System.out.print(cy(String.valueOf(i + 1)) + " " +
                            subjects.get(i).name + "  ");
                    System.out.println();
                    int sn;
                    try { sn = Integer.parseInt(prompt("Subject #:")) - 1; }
                    catch (Exception e) { System.out.println(re("  Invalid.")); pressEnter(); continue; }
                    if (sn < 0 || sn >= subjects.size()) {
                        System.out.println(re("  Invalid.")); pressEnter(); continue;
                    }
                    String ltpsKey = prompt("LTPS type (L/T/P/S):").toUpperCase();
                    timetable.put(key, subjects.get(sn).name + "||" + ltpsKey);
                    System.out.println(gr("  [OK] Slot assigned!"));
                }
            }
            pressEnter();
        }
    }

    // ------------------------------------------------------------------
    //  5. HOLIDAY SIMULATOR  -- simulation, greedy math, HashMap lookup
    // ------------------------------------------------------------------
    static void viewSimulation() {
        clear();
        System.out.println("\n  " + box("HOLIDAY SIMULATOR", YELLOW) + "\n");
        System.out.println("  " + dm("See what happens to your attendance if you skip a day.\n"));

        System.out.print("  Days: ");
        for (int i = 0; i < DAYS.length; i++)
            System.out.print(cy(String.valueOf(i + 1)) + " " + DAYS[i] + "   ");
        System.out.println();

        int dayN;
        try { dayN = Integer.parseInt(prompt("Select day #:")) - 1; }
        catch (Exception e) { System.out.println(re("  Invalid.")); pressEnter(); return; }
        if (dayN < 0 || dayN >= DAYS.length) {
            System.out.println(re("  Invalid.")); pressEnter(); return;
        }
        String day = DAYS[dayN];

        Map<String, Integer> slots = getAffectedSlots(day);

        System.out.println("\n  " + b("Impact of skipping " + day + ":") + "\n");
        if (slots.isEmpty()) {
            System.out.println("  " + gr("[OK] No classes on " + day + ". Safe to skip!"));
        } else {
            System.out.printf("  %-22s %-10s %-10s %-8s %s%n",
                "Subject", "Before", "After", "Delta", "Status");
            System.out.println("  " + hr('-'));
            for (Subject s : subjects) {
                int n = slots.getOrDefault(s.name, 0);
                if (n == 0) continue;
                int before = attPct(s);
                int after  = (int) Math.round(s.attended * 100.0 / (s.total + n));
                int delta  = after - before;
                String aCol = after >= 85 ? GREEN : after >= 80 ? YELLOW : RED;
                System.out.printf("  %-22s %s%-10s%s %s%-10s%s %s%-8s%s %s%n",
                    pad(s.name, 22), GREEN, before + "%", RESET,
                    aCol, after + "%", RESET, RED, delta + "%", RESET, attLabel(after));
            }
        }

        System.out.println("\n  " + hr());
        System.out.println("  " + b("RECOVERY PLANNER -- Classes needed to reach 85%"));
        System.out.println("  " + hr());
        for (Subject s : subjects) {
            int need = classesNeeded(s);
            if (need > 0)
                System.out.println("  " + pad(s.name, 22) + " " +
                    ye("Need " + need + " consecutive classes attended"));
            else
                System.out.println("  " + pad(s.name, 22) + " " +
                    gr("[OK] Already safe at " + attPct(s) + "%"));
        }

        System.out.println();
        pressEnter();
    }

    // ------------------------------------------------------------------
    //  6. SKILL EXCHANGE  -- filter, map, linear search, Set (tags)
    // ------------------------------------------------------------------
    static void viewSkills() {
        while (true) {
            clear();
            System.out.println("\n  " + box("SKILL EXCHANGE", CYAN) + "\n");

            // Deduplicate tags using LinkedHashSet  (DSA: Set)
            Set<String> allTags = skills.stream()
                .flatMap(s -> s.tags.stream())
                .collect(Collectors.toCollection(LinkedHashSet::new));

            for (int i = 0; i < skills.size(); i++) {
                Skill s = skills.get(i);
                String typeLabel = s.type.equals("offer") ? gr("[Offering]") : ye("[Requesting]");
                System.out.println("  " + cy((i + 1) + ".") + " " + b(s.name) +
                    "  " + typeLabel + "  " + dm("by " + s.user + " | " + s.role));
                if (s.desc  != null && !s.desc.isEmpty())
                    System.out.println("     " + dm(s.desc));
                if (s.avail != null && !s.avail.isEmpty())
                    System.out.println("     " + dm("Avail: " + s.avail));
                System.out.println("     " + s.tags.stream()
                    .map(t -> bl("[" + t + "]")).collect(Collectors.joining(" ")));
                System.out.println();
            }

            System.out.println("  " + hr());
            System.out.println("  " + cy("O") + " Offer   " + cy("R") + " Request   " +
                               cy("C") + " Connect   " + cy("F") + " Filter by tag   " +
                               cy("D") + " Delete   " + cy("0") + " Back\n");

            String choice = prompt("-> Action:").toUpperCase();
            if (choice.equals("0")) return;

            switch (choice) {
                case "O", "R" -> {
                    String type = choice.equals("O") ? "offer" : "request";
                    System.out.println("\n  " + b(type.equals("offer") ? "Offer a Skill" : "Request Help"));
                    String name = prompt("Skill/Subject name:");
                    if (name.isEmpty()) { System.out.println(re("  Empty.")); pressEnter(); continue; }
                    String desc  = prompt("Description:");
                    String avail = prompt("Availability (e.g. Weekdays 4-6pm):");
                    String tagIn = prompt("Tags (comma separated):");
                    List<String> tags = Arrays.stream(tagIn.split(","))
                        .map(String::trim).filter(t -> !t.isEmpty())
                        .collect(Collectors.toList());
                    skills.add(new Skill(newId("skill"), name, type,
                        USER_NAME, USER_ROLE, tags, desc, avail));
                    System.out.println(gr("  [OK] Listing added!"));
                    pressEnter();
                }
                case "C" -> {
                    String ns = prompt("Skill # to connect:");
                    try {
                        Skill s = skills.get(Integer.parseInt(ns) - 1);
                        System.out.println("\n  Connecting with " + b(s.user) +
                            " about " + b(s.name));
                        String msg     = prompt("Your message:");
                        String contact = prompt("Your contact (WhatsApp/Email):");
                        Notification nn = new Notification(newId("inbox"), "connect_sent",
                            "Connect request sent to " + s.user,
                            "For: \"" + s.name + "\"\n" + msg + "\nContact: " +
                            (contact.isEmpty() ? "Not provided" : contact),
                            s.user, true);
                        inbox.add(0, nn);
                        System.out.println(gr("  [OK] Message sent to " + s.user +
                            "! (See Inbox for record)"));
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                case "F" -> {
                    System.out.println("  Available tags: " + allTags.stream()
                        .map(t -> bl("[" + t + "]")).collect(Collectors.joining(" ")));
                    String tag = prompt("Tag to filter:");
                    List<Skill> found = skills.stream()
                        .filter(s -> s.tags.contains(tag.toLowerCase()))
                        .collect(Collectors.toList());
                    System.out.println("\n  " + b("Skills tagged [" + tag + "]:"));
                    if (found.isEmpty()) System.out.println(re("  None found."));
                    else for (int i = 0; i < found.size(); i++)
                        System.out.println("  " + (i + 1) + ". " + found.get(i).name +
                            "  " + dm("by " + found.get(i).user));
                    pressEnter();
                }
                case "D" -> {
                    String ns = prompt("Skill # to delete:");
                    try {
                        int idx = Integer.parseInt(ns) - 1;
                        if (confirm("Delete \"" + skills.get(idx).name + "\"?")) {
                            skills.remove(idx);
                            System.out.println(gr("  [OK] Deleted."));
                        }
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                default -> { System.out.println(re("  Invalid.")); pressEnter(); }
            }
        }
    }

    // ------------------------------------------------------------------
    //  7. MARKETPLACE  -- filter (multi-condition), sort (price), map
    // ------------------------------------------------------------------
    static void viewMarketplace() {
        while (true) {
            clear();
            System.out.println("\n  " + box("MARKETPLACE -- Notes & Books", MAGENTA) + "\n");

            System.out.println("  Filter -- " + cy("1") + " All   " + cy("2") +
                               " Notes   " + cy("3") + " Books   " + cy("4") + " By subject");
            String fChoice = prompt("Filter:");

            // Multi-condition filter  (DSA: stream filter chaining)
            List<MarketItem> filtered = market.stream()
                .filter(m -> !fChoice.equals("2") || m.cat.equals("notes"))
                .filter(m -> !fChoice.equals("3") || m.cat.equals("book"))
                .collect(Collectors.toList());

            if (fChoice.equals("4")) {
                String sub = prompt("Subject name:");
                filtered = filtered.stream()
                    .filter(m -> m.subject != null &&
                                 m.subject.toLowerCase().contains(sub.toLowerCase()))
                    .collect(Collectors.toList());
            }

            // Sort by price ascending  (DSA: Comparator)
            filtered.sort(Comparator.comparingInt(m -> m.price));

            System.out.println();
            System.out.printf("  %-4s %-28s %-8s %-20s %-8s %s%n",
                "#", "Title", "Cat", "Subject", "Price", "Seller");
            System.out.println("  " + hr('-'));
            for (int i = 0; i < filtered.size(); i++) {
                MarketItem m = filtered.get(i);
                String catLabel = m.cat.equals("notes") ? bl("[Notes]") : mg("[Book] ");
                System.out.printf("  %s %-28s %s  %s %-8s %s%n",
                    cy(pad(String.valueOf(i + 1), 3)), pad(m.title, 28),
                    catLabel,
                    dm(pad(m.subject == null ? "-" : m.subject, 20)),
                    gr("Rs." + m.price), dm(m.seller));
                if (m.desc != null && !m.desc.isEmpty())
                    System.out.println("       " + dm(
                        m.desc.substring(0, Math.min(70, m.desc.length())) +
                        (m.desc.length() > 70 ? "..." : "")));
            }

            if (filtered.isEmpty()) System.out.println("  " + dm("No items found."));

            System.out.println("\n  " + cy("L") + " List new   " + cy("B") + " Buy/Contact   " +
                               cy("D") + " Delete   " + cy("0") + " Back\n");
            String choice = prompt("-> Action:").toUpperCase();
            if (choice.equals("0")) return;

            switch (choice) {
                case "L" -> {
                    System.out.println("\n  " + b("List New Item"));
                    String title = prompt("Title:");
                    if (title.isEmpty()) { System.out.println(re("  Empty.")); pressEnter(); continue; }
                    System.out.println("  Category: " + cy("1") + " Notes   " + cy("2") + " Book");
                    String cat = prompt("Category #:").equals("2") ? "book" : "notes";
                    String sub  = prompt("Subject:");
                    String sem  = prompt("Semester:");
                    int price;
                    try { price = Integer.parseInt(prompt("Price (Rs.):")); }
                    catch (Exception e) { price = 0; }
                    String cond = cat.equals("book") ? prompt("Condition (New/Good/Used):") : null;
                    String desc = prompt("Description:");
                    market.add(new MarketItem(newId("market"), title, cat,
                        sub, sem, price, USER_NAME, cond, desc));
                    System.out.println(gr("  [OK] Item listed!"));
                    pressEnter();
                }
                case "B" -> {
                    String ns = prompt("Item # to contact:");
                    try {
                        MarketItem m = filtered.get(Integer.parseInt(ns) - 1);
                        if (m.seller.equals(USER_NAME)) {
                            System.out.println(ye("  That is your own listing!"));
                            pressEnter(); continue;
                        }
                        System.out.println("\n  " + b("Contact Seller:") + " " + m.seller +
                            "  " + b("for") + " " + m.title + "  " + gr("Rs." + m.price));
                        String msg     = prompt("Your message:");
                        String contact = prompt("Your contact (WhatsApp/Email):");
                        String offer   = prompt("Offer price (Rs., Enter to skip):");
                        String body = (offer.isEmpty()
                            ? "At listed price: Rs." + m.price
                            : "Offer: Rs." + offer + " (listed: Rs." + m.price + ")")
                            + "\nMsg: " + msg
                            + "\nContact: " + (contact.isEmpty() ? "Not provided" : contact);
                        Notification nn = new Notification(newId("inbox"), "buy_sent",
                            "Inquiry sent to " + m.seller + " for \"" + m.title + "\"",
                            body, m.seller, true);
                        inbox.add(0, nn);
                        System.out.println(gr("  [OK] Message sent to " + m.seller +
                            "! (See Inbox for record)"));
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                case "D" -> {
                    String ns = prompt("Item # to delete:");
                    try {
                        MarketItem m = filtered.get(Integer.parseInt(ns) - 1);
                        if (!m.seller.equals(USER_NAME)) {
                            System.out.println(re("  You can only delete your own listings."));
                            pressEnter(); continue;
                        }
                        if (confirm("Delete \"" + m.title + "\"?")) {
                            market.remove(m);
                            System.out.println(gr("  [OK] Deleted."));
                        }
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                default -> { System.out.println(re("  Invalid.")); pressEnter(); }
            }
        }
    }

    // ------------------------------------------------------------------
    //  8. INBOX  -- sort by timestamp (queue), filter unread, mark-all
    // ------------------------------------------------------------------
    static void viewInbox() {
        while (true) {
            clear();
            long unread = inbox.stream().filter(n -> !n.read).count();
            System.out.println("\n  " + box("INBOX -- Notifications & Messages", YELLOW) + "\n");

            // Sort by timestamp newest first  (DSA: sort on timestamp = queue by time)
            List<Notification> sorted = inbox.stream()
                .sorted(Comparator.comparingLong((Notification n) -> n.ts).reversed())
                .collect(Collectors.toList());

            if (sorted.isEmpty()) {
                System.out.println("  " + dm("Your inbox is empty."));
            } else {
                for (int i = 0; i < sorted.size(); i++) {
                    Notification n = sorted.get(i);
                    String dot  = n.read ? dm("[ ]") : RED + BOLD + "[*]" + RESET;
                    String when = dm(timeAgo(n.ts));
                    System.out.println("  " + dot + " " + cy((i + 1) + ".") +
                        " " + BOLD + n.title + RESET + "  " + when);
                    String preview = n.body == null ? "" : n.body.split("\n")[0];
                    if (preview.length() > 60) preview = preview.substring(0, 60) + "...";
                    System.out.println("       " + dm(preview));
                    System.out.println();
                }
            }

            if (unread > 0) System.out.println("  " + re(b(unread + " unread messages")));

            System.out.println("  " + cy("R") + " Read full   " + cy("M") + " Mark all read   " +
                               cy("D") + " Delete   " + cy("0") + " Back\n");
            String choice = prompt("-> Action:").toUpperCase();
            if (choice.equals("0")) return;

            switch (choice) {
                case "R" -> {
                    String ns = prompt("Message # to read:");
                    try {
                        Notification msg = sorted.get(Integer.parseInt(ns) - 1);
                        clear();
                        System.out.println("\n  " + box("MESSAGE DETAIL", YELLOW) + "\n");
                        System.out.println("  " + b("From/Title:") + " " + msg.title);
                        System.out.println("  " + b("Time:")       + " " + timeAgo(msg.ts));
                        System.out.println("  " + b("Type:")       + " " + msg.type);
                        System.out.println("\n  " + b("Body:"));
                        if (msg.body != null)
                            for (String ln : msg.body.split("\n"))
                                System.out.println("  " + ln);
                        Notification orig = inbox.stream()
                            .filter(x -> x.id.equals(msg.id)).findFirst().orElse(null);
                        if (orig != null) orig.read = true;
                        System.out.println();
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                case "M" -> {
                    inbox.forEach(n -> n.read = true);
                    System.out.println(gr("  [OK] All marked as read."));
                    pressEnter();
                }
                case "D" -> {
                    String ns = prompt("Message # to delete:");
                    try {
                        Notification msg = sorted.get(Integer.parseInt(ns) - 1);
                        String title = msg.title.length() > 40
                            ? msg.title.substring(0, 40) : msg.title;
                        if (confirm("Delete \"" + title + "\"?")) {
                            inbox.removeIf(x -> x.id.equals(msg.id));
                            System.out.println(gr("  [OK] Deleted."));
                        }
                    } catch (Exception e) { System.out.println(re("  Invalid.")); }
                    pressEnter();
                }
                default -> { System.out.println(re("  Invalid.")); pressEnter(); }
            }
        }
    }

    // ------------------------------------------------------------------
    //  MAIN
    // ------------------------------------------------------------------
    public static void main(String[] args) {
        seedData();
        splash();
        mainMenu();
    }
}
