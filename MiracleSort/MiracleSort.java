import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.*;
import java.util.*;
import java.util.List;
import java.util.regex.*;
import javax.imageio.*;

public class MiracleSort {
    static final int WIDTH = 1080;
    static final int HEIGHT = 1920;
    static final int FPS = 60;
    static final int SAMPLE_RATE = 44100;

    static final Color BG_COLOR = new Color(15, 10, 8);
    static final Color PANEL_COLOR = new Color(25, 20, 15);
    static final Color BORDER_COLOR = new Color(180, 150, 80);
    static final Color TEXT_PRIMARY = new Color(250, 240, 220);
    static final Color TEXT_SECONDARY = new Color(160, 140, 120);
    static final Color ACCENT_GOLD = new Color(220, 190, 100);
    static final Color ACCENT_PURPLE = new Color(160, 100, 220);
    static final Color ACCENT_RED = new Color(200, 80, 80);
    static final Color ACCENT_GREEN = new Color(100, 200, 100);

    static Font fontBold24;
    static Font fontBold32;
    static Font fontBold48;
    static Font fontMono26;
    static Font fontCode;

    static int[] array;
    static BufferedImage[] slices;

    static int displayChecks = 0;
    static int numFailedPasses = 0;
    
    static Set<Integer> checkedElements = new HashSet<>();

    static Process ffmpeg;
    static BufferedOutputStream videoOut;
    static WavWriter wavWriter;
    static List<Sound> activeSounds = new ArrayList<>();
    static double lastLeft = 0, lastRight = 0;

    static BufferedImage frameImage;
    static Graphics2D g;
    static byte[] frameBytes;

    static double[] sliceX = new double[10];
    static double[] sliceY = new double[10];
    static double[] sliceRotation = new double[10];

    static int activeLine = -1;
    static String[] codeLines = {
        "public class MiracleSort {",
        "    static boolean isSorted(int[] arr) {",
        "        for (int i = 0; i < arr.length - 1; i++) {",
        "            if (arr[i] > arr[i + 1]) return false;",
        "        }",
        "        return true;",
        "    }",
        "",
        "    static void miracleSort(int[] arr) {",
        "        while (!isSorted(arr)) {",
        "            waitForMiracle();",
        "        }",
        "    }",
        "}"
    };

    enum State {
        INTRO, SHUFFLE, CHECKING, FAILED_CHECK, WAITING, MIRACLE_EVENT, FINAL_CHECK, SUCCESS, END_CARD
    }
    static State currentState = State.INTRO;
    static String subtitle = "Wait until the array becomes sorted by miracle.";
    static String miracleMsg = "";

    static class SortEvent {
        Type type;
        int durationFrames;
        int codeLine;
        int idx1 = -1, idx2 = -1;
        int[] arrayState;
        Sound audioCue;
        
        enum Type { IDLE, SHUFFLE, CHECK_PAIR, FAILED_PAIR, WAIT, MIRACLE, FINAL_CHECK, SUCCESS }
    }
    static List<SortEvent> timeline = new ArrayList<>();

    static class Particle {
        double x, y, vx, vy, rotation, rotationSpeed, size, alpha = 1.0;
        Color color;
        int shape; // 0 = rect, 1 = star, 2 = circle
    }
    static List<Particle> particles = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");

        fontBold24 = new Font("Serif", Font.BOLD, 24);
        fontBold32 = new Font("Serif", Font.BOLD, 32);
        fontBold48 = new Font("Serif", Font.BOLD, 48);
        fontMono26 = new Font("Monospaced", Font.PLAIN, 26);
        fontCode = new Font("Monospaced", Font.PLAIN, 28);

        File imgFile = new File("cat.jpg");
        if(!imgFile.exists()) {
            System.err.println("cat.jpg not found! Creating dummy image.");
            sourceImg = new BufferedImage(960, 500, BufferedImage.TYPE_INT_RGB);
            Graphics2D tg = sourceImg.createGraphics();
            tg.setColor(new Color(255, 230, 200));
            tg.fillRect(0,0,960,500);
            tg.setColor(new Color(50, 40, 30));
            tg.fillOval(400, 170, 160, 160);
            tg.dispose();
        } else {
            sourceImg = ImageIO.read(imgFile);
        }

        BufferedImage scaledImg = new BufferedImage(960, 500, BufferedImage.TYPE_INT_ARGB);
        Graphics2D sg = scaledImg.createGraphics();
        sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        sg.drawImage(sourceImg, 0, 0, 960, 500, null);
        sg.dispose();

        slices = new BufferedImage[10];
        for(int i=0; i<10; i++) {
            slices[i] = scaledImg.getSubimage(i * 96, 0, 96, 500);
        }

        File exportsDir = new File("exports");
        if (!exportsDir.exists()) exportsDir.mkdirs();

        wavWriter = new WavWriter("exports/audio.wav");

        ProcessBuilder pb = new ProcessBuilder(
            "ffmpeg", "-y", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "1080x1920", "-r", "60",
            "-i", "-", "-an", "-c:v", "libx264", "-preset", "fast", "-pix_fmt", "yuv420p", "exports/temp_video.mp4"
        );
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        ffmpeg = pb.start();
        videoOut = new BufferedOutputStream(ffmpeg.getOutputStream(), 1080 * 1920 * 4);

        frameImage = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        g = frameImage.createGraphics();

        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        frameBytes = new byte[1080 * 1920 * 4];

        array = new int[10];
        for(int i=0; i<10; i++) array[i] = i;

        runSort();
        processTimeline();

        videoOut.flush();
        videoOut.close();
        ffmpeg.waitFor();
        wavWriter.close();

        System.out.println("Muxing audio and video...");
        ProcessBuilder muxPb = new ProcessBuilder(
            "ffmpeg", "-y", "-i", "exports/temp_video.mp4", "-i", "exports/audio.wav", "-c:v", "copy", "-c:a", "aac", "-b:a", "128k", "exports/output.mp4"
        );
        muxPb.redirectError(ProcessBuilder.Redirect.INHERIT);
        Process mux = muxPb.start();
        mux.waitFor();

        new File("exports/temp_video.mp4").delete();
        System.out.println("Done! Saved as exports/output.mp4");
    }

    static BufferedImage sourceImg;

    static void addEvent(SortEvent.Type type, int frames, int line, int idx1, int idx2, Sound sound) {
        SortEvent e = new SortEvent();
        e.type = type;
        e.durationFrames = frames;
        e.codeLine = line;
        e.idx1 = idx1;
        e.idx2 = idx2;
        e.arrayState = array.clone();
        e.audioCue = sound;
        timeline.add(e);
    }

    static void runSort() throws Exception {
        int n = array.length;
        
        addEvent(SortEvent.Type.IDLE, 60, -1, -1, -1, new IntroDrone());
        
        Random rand = new Random(42);
        for (int i = n - 1; i > 0; i--) {
            int index = rand.nextInt(i + 1);
            int a = array[index];
            array[index] = array[i];
            array[i] = a;
        }
        addEvent(SortEvent.Type.SHUFFLE, 60, -1, -1, -1, null);
        addEvent(SortEvent.Type.IDLE, 30, 9, -1, -1, null);

        int maxChecks = 3;
        for (int attempt = 0; attempt < maxChecks; attempt++) {
            boolean isSorted = true;
            for (int i = 0; i < n - 1; i++) {
                addEvent(SortEvent.Type.CHECK_PAIR, 30, 2, i, i+1, new CheckTone(i));
                if (array[i] > array[i + 1]) {
                    addEvent(SortEvent.Type.FAILED_PAIR, 40, 3, i, i+1, new FailedTone());
                    isSorted = false;
                    break;
                }
            }
            if (!isSorted) {
                addEvent(SortEvent.Type.WAIT, 180, 10, -1, -1, new WaitingTone());
            } else {
                break;
            }
        }

        // Miracle Event!
        addEvent(SortEvent.Type.MIRACLE, 240, 9, -1, -1, new MiracleTone());
        for(int i=0; i<n; i++) array[i] = i; // Sort magically
        
        // Final verification
        for (int i = 0; i < n - 1; i++) {
            addEvent(SortEvent.Type.FINAL_CHECK, 20, 2, i, i+1, new SuccessTone(i));
        }
        
        addEvent(SortEvent.Type.SUCCESS, 240, 5, -1, -1, new FinalChord());
        addEvent(SortEvent.Type.IDLE, 120, -1, -1, -1, null);
    }

    static double smoothStep(double p) {
        return p * p * (3 - 2 * p);
    }

    static void spawnDust(int count) {
        for(int i=0; i<count; i++) {
            Particle p = new Particle();
            p.x = 40 + Math.random() * 1000;
            p.y = 180 + Math.random() * 600;
            p.vx = (Math.random() - 0.5) * 1.0;
            p.vy = -0.5 - Math.random() * 1.5;
            p.rotationSpeed = (Math.random() - 0.5) * 0.05;
            p.size = 2 + Math.random() * 4;
            p.color = new Color(255, 240, 200, 100);
            p.shape = 2; // circle
            particles.add(p);
        }
    }

    static void spawnMiracleParticles() {
        for(int i=0; i<150; i++) {
            Particle p = new Particle();
            p.x = WIDTH / 2.0 + (Math.random() - 0.5) * 800;
            p.y = 480 + (Math.random() - 0.5) * 400;
            p.vx = (Math.random() - 0.5) * 4.0;
            p.vy = -2.0 - Math.random() * 6.0;
            p.rotationSpeed = (Math.random() - 0.5) * 0.2;
            p.size = 5 + Math.random() * 10;
            p.color = Math.random() > 0.5 ? ACCENT_PURPLE : ACCENT_GOLD;
            p.shape = Math.random() > 0.5 ? 1 : 0; 
            particles.add(p);
        }
    }
    
    static void spawnConfetti() {
        for(int i=0; i<200; i++) {
            Particle p = new Particle();
            p.x = WIDTH / 2.0 + (Math.random() - 0.5) * 800;
            p.y = 100 + Math.random() * 200;
            p.vx = (Math.random() - 0.5) * 12;
            p.vy = -5 - Math.random() * 15;
            p.rotationSpeed = (Math.random() - 0.5) * 0.3;
            p.size = 10 + Math.random() * 12;
            p.color = ACCENT_GREEN;
            if(Math.random() > 0.3) p.color = ACCENT_GOLD;
            if(Math.random() > 0.8) p.color = TEXT_PRIMARY;
            p.shape = 0;
            particles.add(p);
        }
    }

    static void updateParticles() {
        for(int i=particles.size()-1; i>=0; i--) {
            Particle p = particles.get(i);
            p.x += p.vx;
            p.y += p.vy;
            p.rotation += p.rotationSpeed;
            if (p.shape != 2) p.vy += 0.2; // gravity for confetti/stars
            p.alpha -= 0.005;
            if(p.alpha <= 0 || p.y > HEIGHT) particles.remove(i);
        }
    }

    static int globalFrameCounter = 0;

    static void processTimeline() throws Exception {
        for (int i=0; i<10; i++) {
            sliceX[i] = 60 + i * 96;
            sliceY[i] = 230;
            sliceRotation[i] = 0;
        }

        for (int eIdx = 0; eIdx < timeline.size(); eIdx++) {
            SortEvent event = timeline.get(eIdx);

            if (event.audioCue != null) activeSounds.add(event.audioCue);

            for (int f = 0; f < event.durationFrames; f++) {
                activeLine = event.codeLine;
                double p = smoothStep((double)f / (event.durationFrames - 1 == 0 ? 1 : event.durationFrames - 1));

                if (event.type == SortEvent.Type.SHUFFLE) {
                    for (int i=0; i<10; i++) {
                        int slice = event.arrayState[i];
                        double startX = 60 + slice * 96;
                        double endX = 60 + i * 96;
                        sliceX[slice] = startX + (endX - startX) * p;
                    }
                } else if (event.type == SortEvent.Type.MIRACLE) {
                    for (int i=0; i<10; i++) {
                        int currentPos = -1;
                        for(int j=0; j<10; j++) if(event.arrayState[j] == i) currentPos = j;
                        double startX = 60 + currentPos * 96;
                        double endX = 60 + i * 96;
                        
                        // Mystical floating interpolation
                        double floatP = smoothStep(p);
                        sliceX[i] = startX + (endX - startX) * floatP;
                        
                        double arc = Math.sin(p * Math.PI) * 100;
                        sliceY[i] = 230 - arc;
                        sliceRotation[i] = Math.sin(p * Math.PI * 2.0 + i) * 0.1;
                    }
                }

                if (event.type == SortEvent.Type.CHECK_PAIR || event.type == SortEvent.Type.FAILED_PAIR) {
                    if (f == 0) displayChecks++;
                }
                
                if (event.type == SortEvent.Type.FAILED_PAIR && f == 0) {
                    numFailedPasses++;
                    subtitle = "Not sorted yet... (" + numFailedPasses + " attempts)";
                }

                if (event.type == SortEvent.Type.WAIT) {
                    subtitle = "Praying for a miracle...";
                    if (f % 5 == 0) spawnDust(1);
                    for(int i=0; i<10; i++) {
                        sliceY[i] = 230 + Math.sin(globalFrameCounter * 0.05 + i) * 10;
                    }
                } else if (event.type != SortEvent.Type.MIRACLE) {
                    for(int i=0; i<10; i++) {
                        sliceY[i] = sliceY[i] * 0.9 + 230 * 0.1; // ease back
                        sliceRotation[i] *= 0.9;
                    }
                }

                if (event.type == SortEvent.Type.FINAL_CHECK) {
                    if (f == event.durationFrames - 1) {
                        checkedElements.add(event.idx1);
                        if (event.idx1 == 8) checkedElements.add(event.idx2);
                    }
                }

                if (event.type == SortEvent.Type.MIRACLE) {
                    subtitle = "MIRACLE EVENT TRIGGERED";
                    if (f == 10) spawnMiracleParticles();
                    if (f % 4 == 0) spawnDust(3);
                } else if (event.type == SortEvent.Type.SUCCESS) {
                    subtitle = "Sorted by miracle!";
                    if (f == 0) spawnConfetti();
                }

                switch (event.type) {
                    case IDLE: currentState = (eIdx == 0) ? State.INTRO : State.END_CARD; break;
                    case SHUFFLE: currentState = State.SHUFFLE; break;
                    case CHECK_PAIR: currentState = State.CHECKING; break;
                    case FAILED_PAIR: currentState = State.FAILED_CHECK; break;
                    case WAIT: currentState = State.WAITING; break;
                    case MIRACLE: currentState = State.MIRACLE_EVENT; break;
                    case FINAL_CHECK: currentState = State.FINAL_CHECK; break;
                    case SUCCESS: currentState = State.SUCCESS; break;
                }

                updateParticles();
                renderFrame(event, f);
                globalFrameCounter++;
            }
        }
    }

    static void drawCard(Graphics2D g, int x, int y, int w, int h, String title, boolean isCodeEditor) {
        g.setColor(PANEL_COLOR);
        g.fillRoundRect(x, y, w, h, 20, 20);
        g.setColor(BORDER_COLOR);
        g.setStroke(new BasicStroke(3));
        g.drawRoundRect(x, y, w, h, 20, 20);

        if (title != null) {
            g.setColor(new Color(40, 30, 20));
            g.fillRoundRect(x+2, y+2, w-4, 50, 18, 18);
            g.setColor(BORDER_COLOR);
            g.drawLine(x, y+52, x+w, y+52);

            if (isCodeEditor) {
                int dotY = y + 18;
                int dotSize = 16;
                g.setColor(new Color(0xff5f57)); g.fillOval(x + 20, dotY, dotSize, dotSize);
                g.setColor(new Color(0xffbd2e)); g.fillOval(x + 45, dotY, dotSize, dotSize);
                g.setColor(new Color(0x28c840)); g.fillOval(x + 70, dotY, dotSize, dotSize);

                g.setColor(TEXT_PRIMARY);
                g.setFont(fontBold24);
                g.drawString(title, x + 105, y + 36);
            } else {
                g.setColor(TEXT_PRIMARY);
                g.setFont(fontBold24);
                g.drawString(title, x + 20, y + 36);
            }
        }
    }

    static void drawSyntaxHighlighted(Graphics2D g, String line, int x, int y) {
        int currentX = x;
        Matcher m = Pattern.compile("[a-zA-Z_]\\w*|\\d+|[^a-zA-Z0-9_\\s]+|\\s+").matcher(line);
        while (m.find()) {
            String t = m.group();
            Color c = TEXT_PRIMARY;
            if (t.matches("public|class|static|void|int|boolean|while|for|if|true|false|return")) c = ACCENT_GOLD;
            else if (t.matches("MiracleSort")) c = ACCENT_PURPLE;
            else if (t.matches("isSorted|miracleSort|waitForMiracle")) c = new Color(150, 200, 250);
            else if (t.matches("\\d+")) c = ACCENT_RED;
            else if (t.matches("[{}\\[\\]()=><+\\-;,\\.!]+")) c = TEXT_SECONDARY;

            g.setColor(c);
            g.drawString(t, currentX, y);
            currentX += g.getFontMetrics().stringWidth(t);
        }
    }

    static void renderFrame(SortEvent event, int frameIdx) throws Exception {
        g.setColor(BG_COLOR);
        g.fillRect(0, 0, WIDTH, HEIGHT);

        // Header
        drawCard(g, 40, 40, 1000, 120, null, false);
        g.setColor(TEXT_PRIMARY);
        g.setFont(fontBold48);
        g.drawString("Algorithm: Miracle Sort", 70, 95);
        g.setFont(fontMono26);
        g.setColor(TEXT_SECONDARY);
        g.drawString(subtitle, 70, 135);
        
        // Complexity
        g.setColor(new Color(40, 30, 20));
        g.fillRoundRect(800, 55, 200, 90, 15, 15);
        g.setColor(BORDER_COLOR);
        g.drawRoundRect(800, 55, 200, 90, 15, 15);
        g.setColor(TEXT_PRIMARY);
        g.setFont(fontBold24);
        g.drawString("Time: O(∞)", 820, 85);
        g.drawString("Space: O(1)", 820, 125);

        // Main Image Panel
        drawCard(g, 40, 180, 1000, 600, null, false);
        
        if (event.type == SortEvent.Type.MIRACLE) {
            double glowAlpha = Math.sin((double)frameIdx / event.durationFrames * Math.PI) * 100;
            g.setColor(new Color(ACCENT_PURPLE.getRed(), ACCENT_PURPLE.getGreen(), ACCENT_PURPLE.getBlue(), (int)glowAlpha));
            g.fillRoundRect(43, 183, 994, 594, 20, 20);
        }

        Shape oldClipSlices = g.getClip();
        g.setClip(43, 183, 994, 594);

        for(int i=0; i<10; i++) {
            drawSlice(i, sliceX[i], sliceY[i], sliceRotation[i], event, frameIdx);
        }

        g.setClip(oldClipSlices);

        // Miracle Meter Panel
        drawCard(g, 40, 800, 1000, 160, "Miracle Probability", false);
        g.setColor(ACCENT_GOLD);
        g.setFont(fontBold48);
        
        double prob = 0.0000000001;
        if (event.type == SortEvent.Type.MIRACLE) prob = 100.0;
        else if (event.type == SortEvent.Type.SUCCESS) prob = 100.0;
        else if (event.type == SortEvent.Type.FINAL_CHECK) prob = 100.0;
        else prob += (Math.random() * 0.00000000005);
        
        String probStr = String.format("%.10f%%", prob);
        if (prob >= 100) probStr = "100.0000000000%";
        g.drawString(probStr, 70, 920);
        
        if (event.type == SortEvent.Type.WAIT) {
            double breath = Math.sin(globalFrameCounter * 0.05) * 50 + 50;
            g.setColor(new Color(255, 255, 255, (int)breath));
            g.setFont(fontMono26);
            int dots = (globalFrameCounter / 30) % 4;
            String d = "";
            for(int i=0; i<dots; i++) d += ".";
            g.drawString("waiting" + d, 600, 910);
        }

        // Stats
        drawCard(g, 40, 980, 1000, 200, "Simulation Stats", false);
        g.setFont(fontMono26);
        g.setColor(TEXT_SECONDARY);
        g.drawString("Checks: ", 70, 1070);
        g.setColor(TEXT_PRIMARY);
        g.drawString(String.format("%04d", displayChecks), 190, 1070);

        g.setColor(TEXT_SECONDARY);
        g.drawString("Swaps: ", 350, 1070);
        g.setColor(TEXT_PRIMARY);
        g.drawString("0000", 450, 1070);

        g.setColor(TEXT_SECONDARY);
        g.drawString("Shuffles: ", 650, 1070);
        g.setColor(TEXT_PRIMARY);
        g.drawString("0001", 800, 1070);

        g.setColor(TEXT_SECONDARY);
        g.drawString("Phase: ", 70, 1130);
        g.setColor(ACCENT_PURPLE);
        g.drawString(event.type.name(), 180, 1130);

        // Code Panel
        int codeY = 1200;
        drawCard(g, 40, codeY, 1000, 600, "MiracleSort.java", true);
        Shape oldClipCode = g.getClip();
        g.setClip(43, codeY + 55, 994, 542);
        g.setFont(fontCode);

        int lineY = codeY + 110;
        int lineX = 60;

        if (activeLine >= 0 && activeLine < codeLines.length) {
            g.setColor(new Color(255, 255, 255, 20));
            g.fillRect(43, lineY + activeLine * 35 - 26, 994, 35);
            g.setColor(ACCENT_GOLD);
            g.fillRect(43, lineY + activeLine * 35 - 26, 4, 35);
        }

        for (int i = 0; i < codeLines.length; i++) {
            int currentY = lineY + i * 35;
            g.setColor(new Color(100, 90, 80));
            String num = String.format("%2d", i + 1);
            g.drawString(num, lineX, currentY);
            drawSyntaxHighlighted(g, codeLines[i], lineX + 60, currentY);
        }
        
        if (event.type == SortEvent.Type.MIRACLE) {
            g.setColor(new Color(0, 0, 0, 150));
            g.fillRect(43, codeY + 55, 994, 542);
            g.setColor(ACCENT_PURPLE);
            g.setFont(fontBold48);
            g.drawString("EXTERNAL MIRACLE EVENT", 180, codeY + 300);
        }
        
        g.setClip(oldClipCode);

        g.setFont(fontBold32);
        g.setColor(TEXT_SECONDARY);
        String footer = "@adjisoft";
        int fw = g.getFontMetrics().stringWidth(footer);
        g.drawString(footer, (WIDTH - fw) / 2, 1860);

        for (Particle p : particles) {
            AffineTransform oldAT = g.getTransform();
            g.translate(p.x, p.y);
            g.rotate(p.rotation);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float)Math.max(0, p.alpha)));
            g.setColor(p.color);
            if (p.shape == 0) {
                g.fillRect((int)(-p.size/2), (int)(-p.size/2), (int)p.size, (int)p.size);
            } else if (p.shape == 2) {
                g.fillOval((int)(-p.size/2), (int)(-p.size/2), (int)p.size, (int)p.size);
            } else {
                g.fillRect((int)(-p.size/2), (int)(-p.size/2), (int)p.size, (int)p.size); // fallback
            }
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
            g.setTransform(oldAT);
        }

        double audioT = globalFrameCounter / 60.0;
        for(int s=0; s<735; s++) {
            double mixL = 0, mixR = 0;

            for(int i=activeSounds.size()-1; i>=0; i--) {
                Sound sound = activeSounds.get(i);
                double[] vals = sound.getSample(SAMPLE_RATE);
                mixL += vals[0];
                mixR += vals[1];
                if(sound.isDone()) activeSounds.remove(i);
            }

            mixL = Math.tanh(mixL);
            mixR = Math.tanh(mixR);

            short sl = (short)(mixL * 32767);
            short sr = (short)(mixR * 32767);
            wavWriter.writeSample(sl, sr);
        }

        int[] pixels = ((DataBufferInt) frameImage.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int idx = i * 4;
            frameBytes[idx] = (byte)(pixel & 0xFF);
            frameBytes[idx+1] = (byte)((pixel >> 8) & 0xFF);
            frameBytes[idx+2] = (byte)((pixel >> 16) & 0xFF);
            frameBytes[idx+3] = (byte)((pixel >> 24) & 0xFF);
        }
        videoOut.write(frameBytes);
    }

    static void drawSlice(int sliceIndex, double x, double y, double rot, SortEvent event, int f) {
        AffineTransform oldAT = g.getTransform();
        g.translate(x + 48, y + 250);
        g.rotate(rot);
        g.translate(-48, -250);
        
        g.drawImage(slices[sliceIndex], 0, 0, 96, 500, null);
        g.setColor(new Color(255, 255, 255, 50));
        g.setStroke(new BasicStroke(2));
        g.drawRect(0, 0, 96, 500);

        int arrayPos = -1;
        if (event.arrayState != null) {
            for(int i=0; i<10; i++) if (event.arrayState[i] == sliceIndex) arrayPos = i;
        }

        boolean isComp = (event.type == SortEvent.Type.CHECK_PAIR || event.type == SortEvent.Type.FINAL_CHECK);
        boolean isFail = (event.type == SortEvent.Type.FAILED_PAIR);

        boolean involvesSlice = false;
        if ((isComp || isFail) && (event.idx1 == arrayPos || event.idx2 == arrayPos)) involvesSlice = true;

        if (involvesSlice && isComp) {
            g.setColor(new Color(255, 255, 255, 60));
            g.fillRect(0, 0, 96, 500);
            g.setColor(TEXT_PRIMARY);
            g.setStroke(new BasicStroke(4));
            g.drawRect(0, 0, 96, 500);
        } else if (involvesSlice && isFail) {
            g.setColor(new Color(ACCENT_RED.getRed(), ACCENT_RED.getGreen(), ACCENT_RED.getBlue(), 120));
            g.fillRect(0, 0, 96, 500);
            g.setColor(ACCENT_RED);
            g.setStroke(new BasicStroke(4));
            g.drawRect(0, 0, 96, 500);
        } else if (checkedElements.contains(sliceIndex)) {
            g.setColor(new Color(ACCENT_GREEN.getRed(), ACCENT_GREEN.getGreen(), ACCENT_GREEN.getBlue(), 50));
            g.fillRect(0, 0, 96, 500);
        }

        if (checkedElements.contains(sliceIndex)) {
            g.setColor(ACCENT_GREEN);
            g.setStroke(new BasicStroke(6));
            g.drawLine(33, 450, 46, 465);
            g.drawLine(46, 465, 70, 435);
        }
        
        g.setTransform(oldAT);
    }
}

abstract class Sound {
    int sampleIdx = 0;
    double[] out = new double[2];
    abstract double[] getSample(int sampleRate);
    abstract boolean isDone();

    static double applyEnvelope(double t, double duration, double a, double d, double s, double r) {
        if (duration < a + d + r) { a = duration * 0.1; d = duration * 0.2; r = duration * 0.3; }
        if (t < a) return t / a;
        if (t < a + d) return 1.0 - (1.0 - s) * ((t - a) / d);
        if (t < duration - r) return s;
        if (t < duration) return s * (duration - t) / r;
        return 0.0;
    }
}

class IntroDrone extends Sound {
    double duration = 1.0;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double f = 100 + t * 50;
        double wave = Math.sin(2 * Math.PI * f * t);
        double env = applyEnvelope(t, duration, 0.5, 0.1, 0.8, 0.5) * 0.2;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * MiracleSort.SAMPLE_RATE; }
}

class CheckTone extends Sound {
    double duration = 0.5;
    double freq;
    public CheckTone(int idx) { freq = 300 + idx * 20; }
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = Math.sin(2 * Math.PI * freq * t);
        double env = applyEnvelope(t, duration, 0.05, 0.1, 0.3, 0.2) * 0.1;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * MiracleSort.SAMPLE_RATE; }
}

class FailedTone extends Sound {
    double duration = 0.6;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double freq = 250 - (t/duration)*100;
        double wave = Math.sin(2 * Math.PI * freq * t);
        double env = applyEnvelope(t, duration, 0.01, 0.1, 0.4, 0.3) * 0.3;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * MiracleSort.SAMPLE_RATE; }
}

class WaitingTone extends Sound {
    double duration = 3.0;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double tremolo = Math.sin(2 * Math.PI * 4 * t) * 0.5 + 0.5;
        double wave = Math.sin(2 * Math.PI * 150 * t);
        double env = applyEnvelope(t, duration, 1.0, 0.1, 0.8, 1.0) * 0.1 * tremolo;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * MiracleSort.SAMPLE_RATE; }
}

class MiracleTone extends Sound {
    double duration = 4.0;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double f1 = 200 + t * 400;
        double f2 = 300 + t * 600;
        double wave1 = Math.sin(2 * Math.PI * f1 * t);
        double wave2 = Math.sin(2 * Math.PI * f2 * t);
        double noise = (Math.random()*2-1) * 0.2;
        double env = applyEnvelope(t, duration, 2.0, 0.1, 1.0, 1.0) * 0.4;
        out[0] = (wave1 + noise) * env; 
        out[1] = (wave2 + noise) * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * MiracleSort.SAMPLE_RATE; }
}

class SuccessTone extends Sound {
    double duration = 0.3;
    double freq;
    public SuccessTone(int idx) { freq = 400 + idx * 30; }
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = Math.sin(2 * Math.PI * freq * t);
        double env = applyEnvelope(t, duration, 0.05, 0.1, 0.3, 0.1) * 0.2;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * MiracleSort.SAMPLE_RATE; }
}

class FinalChord extends Sound {
    double duration = 4.0;
    double[] freqs = {261.63, 329.63, 392.00, 523.25}; // C E G C
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = 0;
        for(double f : freqs) wave += Math.sin(2 * Math.PI * f * t);
        wave /= freqs.length;
        double env = applyEnvelope(t, duration, 0.5, 1.0, 0.5, 2.0) * 0.4;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * MiracleSort.SAMPLE_RATE; }
}

class WavWriter {
    FileOutputStream fos;
    int dataSize = 0;
    String filename;

    public WavWriter(String filename) throws Exception {
        this.filename = filename;
        fos = new FileOutputStream(filename);
        for(int i=0; i<44; i++) fos.write(0);
    }

    public void writeSample(short left, short right) throws Exception {
        fos.write(left & 0xFF);
        fos.write((left >> 8) & 0xFF);
        fos.write(right & 0xFF);
        fos.write((right >> 8) & 0xFF);
        dataSize += 4;
    }

    public void close() throws Exception {
        fos.close();
        RandomAccessFile raf = new RandomAccessFile(filename, "rw");
        raf.seek(0);
        raf.writeBytes("RIFF");
        raf.writeInt(Integer.reverseBytes(36 + dataSize));
        raf.writeBytes("WAVEfmt ");
        raf.writeInt(Integer.reverseBytes(16));
        raf.writeShort(Short.reverseBytes((short)1));
        raf.writeShort(Short.reverseBytes((short)2));
        raf.writeInt(Integer.reverseBytes(44100));
        raf.writeInt(Integer.reverseBytes(44100 * 4));
        raf.writeShort(Short.reverseBytes((short)4));
        raf.writeShort(Short.reverseBytes((short)16));
        raf.writeBytes("data");
        raf.writeInt(Integer.reverseBytes(dataSize));
        raf.close();
    }
}
