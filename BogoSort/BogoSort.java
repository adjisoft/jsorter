import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.*;
import java.util.*;
import java.util.List;
import java.util.regex.*;
import javax.imageio.*;

public class BogoSort {
    static final int WIDTH = 1080;
    static final int HEIGHT = 1920;
    static final int FPS = 60;
    static final int SAMPLE_RATE = 44100;

    static final Color BG_COLOR = new Color(10, 12, 14);
    static final Color PANEL_COLOR = new Color(20, 22, 26);
    static final Color BORDER_COLOR = new Color(50, 55, 65);
    static final Color TEXT_PRIMARY = new Color(240, 240, 245);
    static final Color TEXT_SECONDARY = new Color(150, 160, 175);
    static final Color ACCENT_WARN = new Color(250, 200, 50);
    static final Color ACCENT_ERROR = new Color(255, 60, 60);
    static final Color ACCENT_CHECK = new Color(60, 150, 255);
    static final Color ACCENT_SUCCESS = new Color(80, 240, 100);

    static Font fontBold24;
    static Font fontBold32;
    static Font fontBold48;
    static Font fontMono26;
    static Font fontCode;

    static int[] array;
    static BufferedImage[] slices;
    
    // Rage Icons
    static BufferedImage iconNeutral, iconRage1, iconRage2, iconRage3, iconRage4;
    static BufferedImage iconDemon1, iconDemon2, iconInsane, iconHappy, iconSuperHappy;

    static int displayChecks = 0;
    static int displayShuffles = 0;
    static double displayDelay = 700;
    static double displayRage = 0;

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

    static int activeLine = -1;
    static String[] codeLines = {
        "public class BogoSort {",
        "    static boolean isSorted(int[] arr) {",
        "        for (int i = 0; i < arr.length - 1; i++) {",
        "            if (arr[i] > arr[i + 1]) return false;",
        "        }",
        "        return true;",
        "    }",
        "",
        "    static void bogoSort(int[] arr) {",
        "        while (!isSorted(arr)) {",
        "            shuffle(arr);",
        "        }",
        "    }",
        "}"
    };

    static String subtitle = "Shuffle until sorted";

    static class SortEvent {
        Type type;
        int durationFrames;
        int codeLine;
        int idx1 = -1, idx2 = -1;
        int[] arrayState;
        Sound audioCue;
        double rageLevel;
        
        enum Type { IDLE, INITIAL_SHUFFLE, CHECK_PAIR, FAILED_CHECK, SHUFFLE, LUCKY_SHUFFLE, FINAL_CHECK_PAIR, SUCCESS }
    }
    static List<SortEvent> timeline = new ArrayList<>();

    static class Particle {
        double x, y, vx, vy, rotation, rotationSpeed, size, alpha = 1.0;
        Color color;
    }
    static List<Particle> particles = new ArrayList<>();

    static BufferedImage loadDummyIcon(String name, Color c) {
        BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
        Graphics2D tg = img.createGraphics();
        tg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        tg.setColor(c);
        tg.fillOval(10, 10, 80, 80);
        tg.setColor(Color.BLACK);
        tg.fillOval(30, 40, 10, 10);
        tg.fillOval(60, 40, 10, 10);
        tg.drawArc(35, 50, 30, 20, 180, 180);
        tg.dispose();
        return img;
    }
    
    static BufferedImage loadIcon(String path, Color fallback) {
        try {
            File f = new File(path);
            if (f.exists()) return ImageIO.read(f);
        } catch(Exception e) {}
        return loadDummyIcon(path, fallback);
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");

        fontBold24 = new Font("SansSerif", Font.BOLD, 24);
        fontBold32 = new Font("SansSerif", Font.BOLD, 32);
        fontBold48 = new Font("SansSerif", Font.BOLD, 48);
        fontMono26 = new Font("Monospaced", Font.BOLD, 26);
        fontCode = new Font("Monospaced", Font.PLAIN, 28);

        iconNeutral = loadIcon("faces/neutral.png", new Color(150, 160, 175));
        iconRage1 = loadIcon("faces/rage.png", new Color(200, 150, 50));
        iconRage2 = loadIcon("faces/rage2.png", new Color(220, 120, 50));
        iconRage3 = loadIcon("faces/rage3.png", new Color(240, 80, 50));
        iconRage4 = loadIcon("faces/rage4.png", new Color(255, 50, 50));
        iconDemon1 = loadIcon("faces/demon.png", new Color(200, 0, 50));
        iconDemon2 = loadIcon("faces/demon2.png", new Color(150, 0, 100));
        iconInsane = loadIcon("faces/insane_demon.png", new Color(100, 0, 150));
        iconHappy = loadIcon("faces/happy.png", ACCENT_SUCCESS);
        iconSuperHappy = loadIcon("faces/super_happy.png", ACCENT_SUCCESS);

        File imgFile = new File("Cat.png");
        if(!imgFile.exists()) imgFile = new File("cat.jpg");
        if(!imgFile.exists()) {
            sourceImg = new BufferedImage(960, 500, BufferedImage.TYPE_INT_RGB);
            Graphics2D tg = sourceImg.createGraphics();
            tg.setColor(new Color(200, 200, 220));
            tg.fillRect(0,0,960,500);
            tg.setColor(new Color(40, 40, 50));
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

    static void addEvent(SortEvent.Type type, int frames, int line, int idx1, int idx2, double rage, Sound sound) {
        SortEvent e = new SortEvent();
        e.type = type;
        e.durationFrames = frames;
        e.codeLine = line;
        e.idx1 = idx1;
        e.idx2 = idx2;
        e.rageLevel = rage;
        e.arrayState = array.clone();
        e.audioCue = sound;
        timeline.add(e);
    }

    static void runSort() throws Exception {
        int n = array.length;
        
        addEvent(SortEvent.Type.IDLE, 60, -1, -1, -1, 0, new IntroDrone());
        
        Random rand = new Random(1337); // Deterministic
        
        // Initial Shuffle
        for (int i = n - 1; i > 0; i--) {
            int index = rand.nextInt(i + 1);
            int a = array[index];
            array[index] = array[i];
            array[i] = a;
        }
        addEvent(SortEvent.Type.INITIAL_SHUFFLE, 60, 10, -1, -1, 0, new ShuffleSound(0, 1.0));
        addEvent(SortEvent.Type.IDLE, 30, -1, -1, -1, 0, null);

        int maxShuffles = 210;
        int shuffles = 0;
        
        while (shuffles < maxShuffles) {
            double rage = Math.min(1.0, shuffles / 200.0);
            
            double delayMs = 700;
            if (shuffles > 5) delayMs = 500;
            if (shuffles > 15) delayMs = 300;
            if (shuffles > 35) delayMs = 180;
            if (shuffles > 70) delayMs = 90;
            if (shuffles > 120) delayMs = 45;
            if (shuffles > 170) delayMs = 20;

            int checkFrames = (int)(delayMs * 60 / 1000);
            if (checkFrames < 2) checkFrames = 2;
            
            boolean sorted = true;
            for (int i = 0; i < n - 1; i++) {
                addEvent(SortEvent.Type.CHECK_PAIR, checkFrames, 9, i, i+1, rage, new CheckSound(i, rage));
                if (array[i] > array[i + 1]) {
                    addEvent(SortEvent.Type.FAILED_CHECK, checkFrames, 3, i, i+1, rage, new FailSound(rage));
                    sorted = false;
                    break;
                }
            }
            
            if (!sorted) {
                for (int i = n - 1; i > 0; i--) {
                    int index = rand.nextInt(i + 1);
                    int a = array[index];
                    array[index] = array[i];
                    array[i] = a;
                }
                shuffles++;
                int shuffleFrames = checkFrames * 2;
                if (shuffleFrames < 4) shuffleFrames = 4;
                addEvent(SortEvent.Type.SHUFFLE, shuffleFrames, 10, -1, -1, rage, new ShuffleSound(rage, shuffleFrames / 60.0));
            } else {
                break;
            }
        }

        // ONE LUCKY SHUFFLE
        addEvent(SortEvent.Type.IDLE, 30, -1, -1, -1, 1.0, null);
        for(int i=0; i<n; i++) array[i] = i; 
        addEvent(SortEvent.Type.LUCKY_SHUFFLE, 90, 10, -1, -1, 1.0, new LuckySound());
        addEvent(SortEvent.Type.IDLE, 30, -1, -1, -1, 0, null);
        
        // Final verification
        for (int i = 0; i < n - 1; i++) {
            addEvent(SortEvent.Type.FINAL_CHECK_PAIR, 15, 5, i, i+1, 0, new FinalCheckSound(i));
        }
        
        addEvent(SortEvent.Type.SUCCESS, 240, 5, -1, -1, 0, new SuccessSound());
        addEvent(SortEvent.Type.IDLE, 60, -1, -1, -1, 0, null);
    }

    static double smoothStep(double p) {
        return p * p * (3 - 2 * p);
    }
    
    static void spawnConfetti() {
        Color[] colors = {ACCENT_WARN, ACCENT_CHECK, ACCENT_ERROR, ACCENT_SUCCESS, TEXT_PRIMARY};
        for(int i=0; i<300; i++) {
            Particle p = new Particle();
            p.x = WIDTH / 2.0 + (Math.random() - 0.5) * 800;
            p.y = 100 + Math.random() * 200;
            p.vx = (Math.random() - 0.5) * 15;
            p.vy = -5 - Math.random() * 20;
            p.rotationSpeed = (Math.random() - 0.5) * 0.4;
            p.size = 10 + Math.random() * 15;
            p.color = colors[(int)(Math.random() * colors.length)];
            particles.add(p);
        }
    }

    static void updateParticles(int globalF) {
        for(int i=particles.size()-1; i>=0; i--) {
            Particle p = particles.get(i);
            p.x += p.vx;
            p.vy += 0.4; // gravity
            p.y += p.vy;
            p.rotation += p.rotationSpeed;
            if (globalF > 120) p.alpha -= 0.01;
            if(p.alpha <= 0 || p.y > HEIGHT) particles.remove(i);
        }
    }

    static int globalFrameCounter = 0;

    static void processTimeline() throws Exception {
        for (int i=0; i<10; i++) {
            sliceX[i] = 60 + i * 96;
            sliceY[i] = 230;
        }

        for (int eIdx = 0; eIdx < timeline.size(); eIdx++) {
            SortEvent event = timeline.get(eIdx);

            if (event.audioCue != null) activeSounds.add(event.audioCue);

            for (int f = 0; f < event.durationFrames; f++) {
                activeLine = event.codeLine;
                double p = smoothStep((double)f / (event.durationFrames - 1 == 0 ? 1 : event.durationFrames - 1));
                
                displayRage = event.rageLevel;
                if (event.type == SortEvent.Type.CHECK_PAIR || event.type == SortEvent.Type.FAILED_CHECK) {
                    displayDelay = (event.durationFrames / 60.0) * 1000.0;
                }

                if (event.type == SortEvent.Type.SHUFFLE || event.type == SortEvent.Type.INITIAL_SHUFFLE || event.type == SortEvent.Type.LUCKY_SHUFFLE) {
                    if (f == 0 && event.type != SortEvent.Type.LUCKY_SHUFFLE && event.type != SortEvent.Type.INITIAL_SHUFFLE) displayShuffles++;
                    for (int i=0; i<10; i++) {
                        int slice = event.arrayState[i];
                        double startX = sliceX[slice]; 
                        double endX = 60 + i * 96;
                        sliceX[slice] = startX + (endX - startX) * (f == 0 ? 0 : 0.2); 
                        if (event.type == SortEvent.Type.LUCKY_SHUFFLE) {
                            sliceX[slice] = startX + (endX - startX) * p; 
                        } else {
                            sliceX[slice] += (Math.random()-0.5) * 50 * event.rageLevel * (1.0-p); 
                        }
                    }
                }

                if (event.type == SortEvent.Type.CHECK_PAIR || event.type == SortEvent.Type.FINAL_CHECK_PAIR) {
                    if (f == 0) displayChecks++;
                }

                if (event.type == SortEvent.Type.FINAL_CHECK_PAIR) {
                    if (f == event.durationFrames - 1) {
                        checkedElements.add(event.idx1);
                        if (event.idx1 == 8) checkedElements.add(event.idx2);
                    }
                }
                
                if (event.type == SortEvent.Type.SUCCESS) {
                    if (f == 0) spawnConfetti();
                    updateParticles(f);
                }

                renderFrame(event, f);
                globalFrameCounter++;
            }
            
            if (event.type == SortEvent.Type.SHUFFLE || event.type == SortEvent.Type.INITIAL_SHUFFLE || event.type == SortEvent.Type.LUCKY_SHUFFLE) {
                for (int i=0; i<10; i++) {
                    int slice = event.arrayState[i];
                    sliceX[slice] = 60 + i * 96;
                }
            }
        }
    }
    
    static Color getRageColor(double rage) {
        if (rage <= 0.15) return new Color(120, 140, 160); // muted blue/gray
        if (rage <= 0.45) return new Color(220, 160, 50);  // amber
        if (rage <= 0.80) return ACCENT_ERROR;             // red
        return new Color(150, 0, 100);                     // dark red/purple
    }

    static void drawCard(Graphics2D g, int x, int y, int w, int h, String title, boolean isCodeEditor, SortEvent event) {
        double rage = event.rageLevel;
        int cx = x, cy = y;
        if (rage > 0.6) {
            cx += (Math.random()-0.5) * 10 * (rage - 0.6);
            cy += (Math.random()-0.5) * 10 * (rage - 0.6);
        }
        
        g.setColor(PANEL_COLOR);
        g.fillRect(cx, cy, w, h);
        g.setColor(BORDER_COLOR);
        if (rage > 0.8 && Math.random() > 0.8) g.setColor(ACCENT_WARN);
        g.setStroke(new BasicStroke(3));
        g.drawRect(cx, cy, w, h);

        if (title != null) {
            g.setColor(new Color(30, 32, 38));
            g.fillRect(cx+2, cy+2, w-4, 50);
            g.setColor(BORDER_COLOR);
            g.drawLine(cx, cy+52, cx+w, cy+52);

            if (isCodeEditor) {
                int dotY = cy + 18;
                int dotSize = 16;
                g.setColor(ACCENT_ERROR); g.fillOval(cx + 20, dotY, dotSize, dotSize);
                g.setColor(ACCENT_WARN); g.fillOval(cx + 45, dotY, dotSize, dotSize);
                g.setColor(ACCENT_SUCCESS); g.fillOval(cx + 70, dotY, dotSize, dotSize);

                g.setColor(TEXT_PRIMARY);
                g.setFont(fontBold24);
                g.drawString(title, cx + 105, cy + 36);
            } else {
                g.setColor(TEXT_PRIMARY);
                g.setFont(fontBold24);
                g.drawString(title, cx + 20, cy + 36);
            }
        }
        
        if (rage > 0.7 && event.type != SortEvent.Type.SUCCESS) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setClip(cx, cy, w, h);
            g2.setColor(new Color(ACCENT_WARN.getRed(), ACCENT_WARN.getGreen(), ACCENT_WARN.getBlue(), (int)(20 * rage)));
            for(int i=-w; i<w*2; i+=40) {
                g2.fillPolygon(new int[]{cx+i, cx+i+20, cx+i+20-h, cx+i-h}, new int[]{cy, cy, cy+h, cy+h}, 4);
            }
            g2.dispose();
        }
    }

    static void drawSyntaxHighlighted(Graphics2D g, String line, int x, int y) {
        int currentX = x;
        Matcher m = Pattern.compile("[a-zA-Z_]\\w*|\\d+|[^a-zA-Z0-9_\\s]+|\\s+").matcher(line);
        while (m.find()) {
            String t = m.group();
            Color c = TEXT_PRIMARY;
            if (t.matches("public|class|static|void|int|boolean|while|for|if|true|false|return")) c = new Color(200, 100, 150);
            else if (t.matches("BogoSort")) c = ACCENT_WARN;
            else if (t.matches("isSorted|bogoSort|shuffle")) c = ACCENT_CHECK;
            else if (t.matches("\\d+")) c = ACCENT_ERROR;
            else if (t.matches("[{}\\[\\]()=><+\\-;,\\.!]+")) c = TEXT_SECONDARY;

            g.setColor(c);
            g.drawString(t, currentX, y);
            currentX += g.getFontMetrics().stringWidth(t);
        }
    }

    static void renderFrame(SortEvent event, int frameIdx) throws Exception {
        double shakeX = 0, shakeY = 0;
        if (event.rageLevel > 0.6 && event.type != SortEvent.Type.SUCCESS) {
            shakeX = (Math.random() - 0.5) * 40 * event.rageLevel;
            shakeY = (Math.random() - 0.5) * 40 * event.rageLevel;
        }

        g.setColor(BG_COLOR);
        g.fillRect(0, 0, WIDTH, HEIGHT);

        AffineTransform originalTransform = g.getTransform();
        g.translate(shakeX, shakeY);

        // Header
        drawCard(g, 40, 40, 1000, 120, null, false, event);
        g.setColor(TEXT_PRIMARY);
        g.setFont(fontBold48);
        g.drawString("Bogo Sort", 70, 95);
        g.setFont(fontMono26);
        g.setColor(TEXT_SECONDARY);
        g.drawString(subtitle, 70, 135);
        
        // Complexity
        g.setColor(new Color(30, 20, 20));
        g.fillRect(720, 45, 300, 110);
        g.setColor(BORDER_COLOR);
        g.drawRect(720, 45, 300, 110);
        g.setColor(TEXT_PRIMARY);
        g.setFont(new Font("SansSerif", Font.BOLD, 22));
        g.drawString("Avg: O(n × n!)", 740, 75);
        g.setColor(ACCENT_ERROR);
        g.drawString("Worst: Unbounded", 740, 105);
        g.setColor(TEXT_PRIMARY);
        g.drawString("Space: O(1)", 740, 135);

        // Main Image Panel
        drawCard(g, 40, 180, 1000, 600, null, false, event);
        
        Shape oldClipSlices = g.getClip();
        g.setClip(43, 183, 994, 594);

        boolean rgbSplit = (event.rageLevel > 0.75 && Math.random() > 0.5 && event.type != SortEvent.Type.SUCCESS);

        for(int i=0; i<10; i++) {
            if (rgbSplit) {
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
                g.translate(5, 0);
                drawSlice(i, sliceX[i], sliceY[i], event, frameIdx, true, Color.RED);
                g.translate(-10, 0);
                drawSlice(i, sliceX[i], sliceY[i], event, frameIdx, true, Color.CYAN);
                g.translate(5, 0);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
            } else {
                drawSlice(i, sliceX[i], sliceY[i], event, frameIdx, false, null);
            }
        }

        g.setClip(oldClipSlices);
        
        if (event.type == SortEvent.Type.LUCKY_SHUFFLE) {
            g.setColor(new Color(0, 0, 0, 180));
            g.fillRect(40, 180, 1000, 600);
            g.setColor(ACCENT_WARN);
            g.setFont(fontBold48);
            String txt = "ONE LUCKY SHUFFLE";
            int tw = g.getFontMetrics().stringWidth(txt);
            g.drawString(txt, (WIDTH - tw)/2, 480);
        }
        
        if (event.type == SortEvent.Type.SUCCESS) {
            g.setColor(new Color(0, 0, 0, 180));
            g.fillRect(40, 180, 1000, 600);
            g.setColor(ACCENT_SUCCESS);
            g.setFont(fontBold48);
            String txt = "SORTED!";
            int tw = g.getFontMetrics().stringWidth(txt);
            g.drawString(txt, (WIDTH - tw)/2, 480);
        }

        // Rage Meter Panel
        String meterTitle = (event.type == SortEvent.Type.SUCCESS) ? "RELIEF" : "Rage Meter";
        drawCard(g, 40, 800, 1000, 160, meterTitle, false, event);
        
        // Icon logic
        BufferedImage activeIcon = iconNeutral;
        if (event.type == SortEvent.Type.SUCCESS || event.type == SortEvent.Type.FINAL_CHECK_PAIR) {
            activeIcon = Math.random() > 0.5 ? iconHappy : iconSuperHappy;
        } else {
            if (event.rageLevel <= 0.10) activeIcon = iconNeutral;
            else if (event.rageLevel <= 0.25) activeIcon = iconRage1;
            else if (event.rageLevel <= 0.45) activeIcon = iconRage2;
            else if (event.rageLevel <= 0.65) activeIcon = iconRage3;
            else if (event.rageLevel <= 0.80) activeIcon = iconRage4;
            else if (event.rageLevel <= 0.90) activeIcon = iconDemon1;
            else if (event.rageLevel <= 0.97) activeIcon = iconDemon2;
            else activeIcon = iconInsane;
        }
        
        g.drawImage(activeIcon, 70, 860, 80, 80, null);

        g.setColor(BORDER_COLOR);
        g.fillRect(170, 880, 840, 40);
        
        Color rageColor = getRageColor(event.rageLevel);
        if (event.type == SortEvent.Type.SUCCESS) rageColor = ACCENT_SUCCESS;
        g.setColor(rageColor);
        
        double fillAmount = event.type == SortEvent.Type.SUCCESS ? 0.0 : event.rageLevel;
        int barW = (int)(840 * fillAmount);
        if (event.rageLevel > 0.9 && Math.random() > 0.5 && event.type != SortEvent.Type.SUCCESS) barW = 840; // flicker
        g.fillRect(170, 880, barW, 40);
        
        g.setColor(TEXT_PRIMARY);
        g.setFont(fontBold32);
        if (event.type == SortEvent.Type.SUCCESS) {
            g.drawString("RAGE: 0%", 170, 950);
        } else {
            g.drawString(String.format("RAGE: %.0f%%", event.rageLevel * 100), 170, 950);
        }

        // Stats
        drawCard(g, 40, 980, 1000, 200, "System Stats", false, event);
        g.setFont(fontMono26);
        g.setColor(TEXT_SECONDARY);
        g.drawString("Checks: ", 70, 1070);
        g.setColor(TEXT_PRIMARY);
        g.drawString(String.format("%04d", displayChecks), 190, 1070);

        g.setColor(TEXT_SECONDARY);
        g.drawString("Shuffles: ", 350, 1070);
        g.setColor(TEXT_PRIMARY);
        if (event.rageLevel > 0.8 && Math.random() > 0.8 && event.type != SortEvent.Type.SUCCESS) g.drawString("ERR", 480, 1070);
        else g.drawString(String.format("%04d", displayShuffles), 480, 1070);

        g.setColor(TEXT_SECONDARY);
        g.drawString("Delay: ", 650, 1070);
        g.setColor(TEXT_PRIMARY);
        g.drawString(String.format("%.0fms", displayDelay), 750, 1070);

        g.setColor(TEXT_SECONDARY);
        g.drawString("Status: ", 70, 1130);
        g.setColor(rageColor);
        String stat = event.type.name();
        if (event.rageLevel > 0.9 && Math.random() > 0.8 && event.type != SortEvent.Type.SUCCESS) stat = "CRITICAL FAIL";
        if (event.type == SortEvent.Type.SUCCESS) stat = "SORTED!";
        g.drawString(stat, 180, 1130);

        // Code Panel
        int codeY = 1200;
        drawCard(g, 40, codeY, 1000, 600, "BogoSort.java", true, event);
        Shape oldClipCode = g.getClip();
        g.setClip(43, codeY + 55, 994, 542);
        g.setFont(fontCode);

        int lineY = codeY + 110;
        int lineX = 60;

        if (activeLine >= 0 && activeLine < codeLines.length) {
            g.setColor(new Color(255, 255, 255, 20));
            g.fillRect(43, lineY + activeLine * 35 - 26, 994, 35);
            g.setColor(ACCENT_WARN);
            g.fillRect(43, lineY + activeLine * 35 - 26, 4, 35);
        }

        for (int i = 0; i < codeLines.length; i++) {
            int currentY = lineY + i * 35;
            g.setColor(new Color(100, 110, 120));
            String num = String.format("%2d", i + 1);
            g.drawString(num, lineX, currentY);
            if (event.rageLevel > 0.75 && Math.random() > 0.95 && event.type != SortEvent.Type.SUCCESS) {
                g.setColor(TEXT_PRIMARY);
                g.drawString("$%^&*(#$*(&@#$)", lineX + 60, currentY); // glitch text
            } else {
                drawSyntaxHighlighted(g, codeLines[i], lineX + 60, currentY);
            }
        }
        
        g.setClip(oldClipCode);

        g.setTransform(originalTransform); // Restore before drawing footer/particles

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
            g.fillRect((int)(-p.size/2), (int)(-p.size/2), (int)p.size, (int)p.size);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
            g.setTransform(oldAT);
        }

        // Lowpass filter state
        double alphaLP = 0.6; // soft low pass to prevent painful high freq

        for(int s=0; s<735; s++) {
            double mixL = 0, mixR = 0;

            for(int i=activeSounds.size()-1; i>=0; i--) {
                Sound sound = activeSounds.get(i);
                double[] vals = sound.getSample(SAMPLE_RATE);
                mixL += vals[0];
                mixR += vals[1];
                if(sound.isDone()) activeSounds.remove(i);
            }

            mixL = alphaLP * mixL + (1.0 - alphaLP) * lastLeft;
            mixR = alphaLP * mixR + (1.0 - alphaLP) * lastRight;
            lastLeft = mixL;
            lastRight = mixR;

            // Soft Limiter / Compressor
            mixL = Math.tanh(mixL * 0.9);
            mixR = Math.tanh(mixR * 0.9);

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

    static void drawSlice(int sliceIndex, double x, double y, SortEvent event, int f, boolean glitch, Color c) {
        if (glitch) {
            BufferedImage tinted = new BufferedImage(96, 500, BufferedImage.TYPE_INT_ARGB);
            Graphics2D tg = tinted.createGraphics();
            tg.drawImage(slices[sliceIndex], 0, 0, null);
            tg.setComposite(AlphaComposite.SrcAtop);
            tg.setColor(c);
            tg.fillRect(0,0,96,500);
            tg.dispose();
            g.drawImage(tinted, (int)x, (int)y, 96, 500, null);
        } else {
            g.drawImage(slices[sliceIndex], (int)x, (int)y, 96, 500, null);
        }
        
        g.setColor(new Color(255, 255, 255, 30));
        g.setStroke(new BasicStroke(2));
        g.drawRect((int)x, (int)y, 96, 500);

        int arrayPos = -1;
        if (event.arrayState != null) {
            for(int i=0; i<10; i++) if (event.arrayState[i] == sliceIndex) arrayPos = i;
        }

        boolean isComp = (event.type == SortEvent.Type.CHECK_PAIR || event.type == SortEvent.Type.FINAL_CHECK_PAIR);
        boolean isFail = (event.type == SortEvent.Type.FAILED_CHECK);

        boolean involvesSlice = false;
        if ((isComp || isFail) && (event.idx1 == arrayPos || event.idx2 == arrayPos)) involvesSlice = true;

        if (involvesSlice && isComp) {
            g.setColor(new Color(ACCENT_CHECK.getRed(), ACCENT_CHECK.getGreen(), ACCENT_CHECK.getBlue(), 100));
            g.fillRect((int)x, (int)y, 96, 500);
            g.setColor(ACCENT_CHECK);
            g.setStroke(new BasicStroke(4));
            g.drawRect((int)x, (int)y, 96, 500);
        } else if (involvesSlice && isFail) {
            g.setColor(new Color(ACCENT_ERROR.getRed(), ACCENT_ERROR.getGreen(), ACCENT_ERROR.getBlue(), 120));
            g.fillRect((int)x, (int)y, 96, 500);
            g.setColor(ACCENT_ERROR);
            g.setStroke(new BasicStroke(4));
            g.drawRect((int)x, (int)y, 96, 500);
            
            g.setColor(TEXT_PRIMARY);
            g.setFont(fontBold32);
        } else if (checkedElements.contains(sliceIndex)) {
            g.setColor(new Color(ACCENT_SUCCESS.getRed(), ACCENT_SUCCESS.getGreen(), ACCENT_SUCCESS.getBlue(), 50));
            g.fillRect((int)x, (int)y, 96, 500);
        }
        
        if (event.rageLevel > 0.75 && Math.random() > 0.8 && !glitch && event.type != SortEvent.Type.SUCCESS) {
            g.setColor(Color.WHITE);
            g.fillRect((int)x, (int)(y + Math.random()*400), 96, 10); 
        }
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

    static double lerp(double a, double b, double t) { return a + (b - a) * t; }
    static double smoothstep(double edge0, double edge1, double x) {
        double t = Math.max(0.0, Math.min(1.0, (x - edge0) / (edge1 - edge0)));
        return t * t * (3.0 - 2.0 * t);
    }
}

class IntroDrone extends Sound {
    double duration = 1.0;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double f = 50 + Math.random()*5; // unstable hum
        double wave = Math.sin(2 * Math.PI * f * t);
        if (Math.random() > 0.99) wave += (Math.random()*2-1) * 0.2; // small blips
        double env = applyEnvelope(t, duration, 0.1, 0.1, 0.8, 0.1) * 0.2; // quiet
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * BogoSort.SAMPLE_RATE; }
}

class CheckSound extends Sound {
    double duration;
    double freq;
    double rage;
    public CheckSound(int idx, double rage) { 
        this.rage = rage;
        duration = 0.1;
        freq = 600 + idx * 40 + (rage * 400 * (Math.random()-0.5)); 
    }
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        
        double fmAmount = smoothstep(0.30, 1.0, rage);
        double mod = Math.sin(2 * Math.PI * (50 * fmAmount) * t);
        double wave = Math.sin(2 * Math.PI * (freq + mod * 200 * fmAmount) * t);
        
        double bitcrushAmount = smoothstep(0.70, 1.0, rage);
        if (bitcrushAmount > 0 && Math.random() < bitcrushAmount) wave = (wave > 0 ? 1 : -1) * 0.5;
        
        double vol = lerp(0.18, 0.95, rage);
        double env = applyEnvelope(t, duration, 0.01, 0.05, 0.3, 0.05) * vol;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * BogoSort.SAMPLE_RATE; }
}

class FailSound extends Sound {
    double duration = 0.2;
    double rage;
    public FailSound(double rage) { this.rage = rage; }
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double freq = 300 - (t/duration)*150;
        double wave = Math.sin(2 * Math.PI * freq * t);
        
        double noiseAmount = smoothstep(0.25, 0.85, rage);
        wave += (Math.random()*2-1)*noiseAmount*0.5;
        
        double distortionAmount = smoothstep(0.45, 1.0, rage);
        if (distortionAmount > 0) wave = Math.tanh(wave * (1 + distortionAmount * 4));
        
        double vol = lerp(0.18, 0.95, rage);
        double env = applyEnvelope(t, duration, 0.01, 0.1, 0.4, 0.1) * vol;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * BogoSort.SAMPLE_RATE; }
}

class ShuffleSound extends Sound {
    double duration;
    double rage;
    public ShuffleSound(double rage, double dur) { this.rage = rage; this.duration = dur; }
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        
        double noiseAmount = smoothstep(0.25, 0.85, rage);
        double noise = (Math.random() * 2 - 1) * (0.1 + noiseAmount * 0.9);
        
        double fmAmount = smoothstep(0.30, 1.0, rage);
        double freq = 100 + fmAmount * 800;
        double wave = Math.sin(2 * Math.PI * freq * t) * 0.5 + noise * 0.5;
        
        double distortionAmount = smoothstep(0.45, 1.0, rage);
        if (distortionAmount > 0) wave = Math.tanh(wave * (1 + distortionAmount * 8));
        
        double vol = lerp(0.18, 0.95, rage);
        double env = applyEnvelope(t, duration, 0.01, 0.05, 0.8, 0.05) * vol;
        
        double stereoJitter = (Math.random() * smoothstep(0.60, 1.0, rage));
        out[0] = wave * env * (1.0 - stereoJitter); 
        out[1] = wave * env * (1.0 + stereoJitter);
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * BogoSort.SAMPLE_RATE; }
}

class LuckySound extends Sound {
    double duration = 1.5;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double f = 100 + (t/duration)*1500;
        double wave = Math.sin(2 * Math.PI * f * t);
        double env = applyEnvelope(t, duration, 0.1, 0.1, 1.0, 0.05) * 0.6;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * BogoSort.SAMPLE_RATE; }
}

class FinalCheckSound extends Sound {
    double duration = 0.25;
    double freq;
    public FinalCheckSound(int idx) { freq = 400 + idx * 30; }
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = Math.sin(2 * Math.PI * freq * t);
        double env = applyEnvelope(t, duration, 0.05, 0.1, 0.3, 0.1) * 0.3;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * BogoSort.SAMPLE_RATE; }
}

class SuccessSound extends Sound {
    double duration = 4.0;
    double[] freqs = {261.63, 329.63, 392.00, 523.25, 659.25}; // absurd big C major chord
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = 0;
        for(double f : freqs) wave += Math.sin(2 * Math.PI * f * t);
        wave /= freqs.length;
        if (t < 0.2) wave += (Math.random()*2-1)*0.2; // confetti burst
        double env = applyEnvelope(t, duration, 0.1, 1.0, 0.5, 2.0) * 0.6;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * BogoSort.SAMPLE_RATE; }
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
