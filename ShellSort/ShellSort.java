import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.*;
import java.util.*;
import java.util.List;
import java.util.regex.*;
import javax.imageio.*;

public class ShellSort {
    static final int WIDTH = 1080;
    static final int HEIGHT = 1920;
    static final int FPS = 60;
    static final int SAMPLE_RATE = 44100;
    
    // Technical Notebook Theme
    static final Color BG_COLOR = new Color(24, 26, 27);
    static final Color PANEL_COLOR = new Color(34, 36, 38);
    static final Color BORDER_COLOR = new Color(55, 58, 60);
    static final Color TEXT_PRIMARY = new Color(245, 240, 230);
    static final Color TEXT_SECONDARY = new Color(150, 155, 160);
    static final Color ACCENT_ORANGE = new Color(214, 117, 65);
    static final Color ACCENT_TEAL = new Color(69, 148, 136);
    static final Color ACCENT_RED = new Color(204, 76, 76);
    static final Color ACCENT_GREEN = new Color(133, 153, 0); // muted green
    
    static Font fontBold32;
    static Font fontBold48;
    static Font fontMono26;
    static Font fontCode;
    
    static int[] array;
    static BufferedImage[] slices;
    
    static int displayPasses = 0;
    static int displayComparisons = 0;
    static int displayShifts = 0;
    static Set<Integer> displaySortedElements = new HashSet<>();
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
        "public void shellSort(int[] arr) {",
        "    int n = arr.length;",
        "    for (int gap = n / 2; gap > 0; gap /= 2) {",
        "        for (int i = gap; i < n; i++) {",
        "            int temp = arr[i];",
        "            int j;",
        "            for (j = i; j >= gap && arr[j - gap] > temp; j -= gap) {",
        "                arr[j] = arr[j - gap];",
        "            }",
        "            arr[j] = temp;",
        "        }",
        "    }",
        "}"
    };
    
    enum State {
        INTRO, SHUFFLE, SORTING, FINAL_CHECK, SUCCESS, END_CARD
    }
    static State currentState = State.INTRO;
    
    static class SortEvent {
        enum Type { IDLE, SHUFFLE, GAP_CHANGE, PICK_TEMP, COMPARE, SHIFT, INSERT, CHECK, SUCCESS }
        Type type;
        int durationFrames;
        int codeLine;
        int idx1 = -1, idx2 = -1;
        int tempValue = -1;
        int currentGap = 0;
        int[] arrayState;
        Sound audioCue;
    }
    static List<SortEvent> timeline = new ArrayList<>();
    
    static class Particle {
        double x, y, vx, vy, rotation, rotationSpeed, size, alpha = 1.0;
        Color color;
        int type;
    }
    static List<Particle> confetti = new ArrayList<>();
    
    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        
        fontBold32 = new Font("SansSerif", Font.BOLD, 32);
        fontBold48 = new Font("SansSerif", Font.BOLD, 48);
        fontMono26 = new Font("Monospaced", Font.PLAIN, 26);
        fontCode = new Font("Monospaced", Font.PLAIN, 28);
        
        File imgFile = new File("tiger.jpg");
        if(!imgFile.exists()) {
            System.err.println("tiger.jpg not found! Creating dummy image.");
            sourceImg = new BufferedImage(960, 500, BufferedImage.TYPE_INT_RGB);
            Graphics2D tg = sourceImg.createGraphics();
            tg.setColor(Color.ORANGE);
            tg.fillRect(0,0,960,500);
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
        if (!exportsDir.exists()) {
            exportsDir.mkdirs();
        }
        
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
    
    static int frames(int base, int gap) {
        if (gap == 5) return base * 2;
        if (gap == 2) return (int)(base * 1.5);
        return base;
    }
    
    static void addEvent(SortEvent.Type type, int frames, int line, int idx1, int idx2, int tempVal, int currentGap, Sound sound) {
        SortEvent e = new SortEvent();
        e.type = type;
        e.durationFrames = frames;
        e.codeLine = line;
        e.idx1 = idx1;
        e.idx2 = idx2;
        e.tempValue = tempVal;
        e.currentGap = currentGap;
        e.arrayState = array.clone();
        e.audioCue = sound;
        timeline.add(e);
    }
    
    static void runSort() throws Exception {
        addEvent(SortEvent.Type.IDLE, 30, -1, -1, -1, -1, 0, null);
        addEvent(SortEvent.Type.IDLE, 30, 0, -1, -1, -1, 0, null);
        addEvent(SortEvent.Type.IDLE, 30, 1, -1, -1, -1, 0, null);
        
        // Shuffle
        Random rand = new Random(42);
        for (int i = 9; i > 0; i--) {
            int index = rand.nextInt(i + 1);
            int a = array[index];
            array[index] = array[i];
            array[i] = a;
        }
        addEvent(SortEvent.Type.SHUFFLE, 60, -1, -1, -1, -1, 0, null);
        addEvent(SortEvent.Type.IDLE, 30, -1, -1, -1, -1, 0, null);
        
        int n = array.length;
        for (int gap = n / 2; gap > 0; gap /= 2) {
            addEvent(SortEvent.Type.GAP_CHANGE, 30, 2, gap, -1, -1, gap, new GapChangeSound(gap));
            
            for (int i = gap; i < n; i++) {
                addEvent(SortEvent.Type.IDLE, 10, 3, -1, -1, -1, gap, null);
                
                int temp = array[i];
                addEvent(SortEvent.Type.PICK_TEMP, frames(10, gap), 4, i, -1, temp, gap, new PickSound(i));
                
                int j;
                for (j = i; j >= gap; j -= gap) {
                    addEvent(SortEvent.Type.COMPARE, frames(10, gap), 6, j - gap, i, temp, gap, new CompareSound(array[j - gap], j - gap, gap));
                    
                    if (array[j - gap] > temp) {
                        addEvent(SortEvent.Type.SHIFT, frames(12, gap), 7, j - gap, j, temp, gap, new ShiftSound(gap, j - gap, j));
                        array[j] = array[j - gap];
                    } else {
                        break;
                    }
                }
                array[j] = temp;
                addEvent(SortEvent.Type.INSERT, frames(12, gap), 9, j, -1, temp, gap, new InsertSound(j));
            }
        }
        
        addEvent(SortEvent.Type.IDLE, 30, 11, -1, -1, -1, 0, null);
        
        for (int i = 0; i < n - 1; i++) {
            addEvent(SortEvent.Type.CHECK, 18, -1, i, i+1, -1, 0, new CheckSound(i));
        }
        addEvent(SortEvent.Type.IDLE, 15, -1, -1, -1, -1, 0, null);
        
        addEvent(SortEvent.Type.SUCCESS, 180, -1, -1, -1, -1, 0, new SuccessSound());
        addEvent(SortEvent.Type.IDLE, 60, -1, -1, -1, -1, 0, null);
    }
    
    static double smoothStep(double p) {
        return p * p * (3 - 2 * p);
    }
    
    static void initConfetti() {
        Color[] colors = {ACCENT_RED, ACCENT_GREEN, ACCENT_TEAL, ACCENT_ORANGE, new Color(230, 190, 80)};
        for(int i=0; i<300; i++) {
            Particle p = new Particle();
            p.x = WIDTH / 2.0 + (Math.random() - 0.5) * 800;
            p.y = 100 + Math.random() * 200;
            p.vx = (Math.random() - 0.5) * 12;
            p.vy = -10 - Math.random() * 15;
            p.rotationSpeed = (Math.random() - 0.5) * 0.4;
            p.type = Math.random() > 0.5 ? 0 : 1;
            p.size = 10 + Math.random() * 20;
            p.color = colors[(int)(Math.random() * colors.length)];
            confetti.add(p);
        }
    }

    static void updateConfetti(int f) {
        for(Particle p : confetti) {
            p.x += p.vx;
            p.vy += 0.4;
            p.y += p.vy;
            p.rotation += p.rotationSpeed;
            if(f > 120) p.alpha -= 1.0/60.0;
            if(p.alpha < 0) p.alpha = 0;
        }
    }
    
    static void processTimeline() throws Exception {
        for (int i=0; i<10; i++) {
            sliceX[i] = 60 + i * 96;
            sliceY[i] = 200;
        }
        
        for (int eIdx = 0; eIdx < timeline.size(); eIdx++) {
            SortEvent event = timeline.get(eIdx);
            
            if (event.audioCue != null) {
                activeSounds.add(event.audioCue);
            }
            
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
                } else if (event.type == SortEvent.Type.PICK_TEMP) {
                    sliceY[event.tempValue] = 200 + 150 * p;
                } else if (event.type == SortEvent.Type.SHIFT) {
                    int movingSlice = event.arrayState[event.idx1];
                    double startX = 60 + event.idx1 * 96;
                    double endX = 60 + event.idx2 * 96;
                    sliceX[movingSlice] = startX + (endX - startX) * p;
                } else if (event.type == SortEvent.Type.INSERT) {
                    double startX = sliceX[event.tempValue]; 
                    double endX = 60 + event.idx1 * 96;
                    double startY = 350;
                    double endY = 200;
                    if (f == 0) startX = 60 + event.tempValue * 96; // original temp X pos is roughly its index or where it was picked
                    // Wait, finding exact startX: it's wherever it was picked. But its X may have drifted if we didn't track it cleanly.
                    // Better to just calculate from its origin index: it was picked from `event.idx2`? No `temp` picked from `i`.
                    // But wait, the `event.tempValue` doesn't know `i` explicitly unless we pass it.
                    // Let's just animate its X to the target endX cleanly.
                    if (f == 0) sliceX[event.tempValue] = 60 + (event.arrayState[event.idx1] == event.tempValue ? event.idx1 : -1) * 96;
                    // It's safer to just set X instantly if it hasn't moved horizontally. 
                    sliceX[event.tempValue] = endX; // It jumps horizontally, then moves UP.
                    sliceY[event.tempValue] = startY + (endY - startY) * p;
                }
                
                if (f == 0) {
                    if (event.type == SortEvent.Type.COMPARE) displayComparisons++;
                    if (event.type == SortEvent.Type.SHIFT) displayShifts++;
                    if (event.type == SortEvent.Type.GAP_CHANGE) displayPasses++;
                    if (event.type == SortEvent.Type.CHECK && event.idx1 == 0) {
                        for (int i = 0; i < 10; i++) displaySortedElements.add(i);
                    }
                }
                
                double screenShake = 0;
                
                if (event.type == SortEvent.Type.CHECK) {
                    if (f == event.durationFrames - 1) {
                        checkedElements.add(event.idx1);
                        if (event.idx1 == 8) checkedElements.add(event.idx2);
                    }
                } else if (event.type == SortEvent.Type.SUCCESS) {
                    if (f == 0) initConfetti();
                    if (f < 20) screenShake = 15.0 * (20 - f) / 20.0;
                    updateConfetti(f);
                }
                
                if (event.type == SortEvent.Type.CHECK) currentState = State.FINAL_CHECK;
                else if (event.type == SortEvent.Type.SUCCESS) currentState = State.SUCCESS;
                else if (event.type == SortEvent.Type.IDLE && eIdx == timeline.size() - 1) currentState = State.END_CARD;
                else currentState = State.SORTING;
                
                renderFrame(event, screenShake);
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
            Shape oldClip = g.getClip();
            g.setClip(new RoundRectangle2D.Float(x, y, w, h, 20, 20));
            g.setColor(new Color(20, 22, 23));
            g.fillRect(x, y, w, 60);
            g.setClip(oldClip);
            
            g.setColor(BORDER_COLOR);
            g.drawLine(x, y+60, x+w, y+60);
            
            if (isCodeEditor) {
                int dotY = y + 22;
                int dotSize = 16;
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                
                g.setColor(new Color(0xff5f57));
                g.fillOval(x + 20, dotY, dotSize, dotSize);
                g.setColor(new Color(0xffbd2e));
                g.fillOval(x + 45, dotY, dotSize, dotSize);
                g.setColor(new Color(0x28c840));
                g.fillOval(x + 70, dotY, dotSize, dotSize);
                
                g.setColor(TEXT_SECONDARY);
                g.setFont(new Font("SansSerif", Font.BOLD, 24));
                g.drawString(title, x + 105, y + 40);
            } else {
                g.setColor(TEXT_SECONDARY);
                g.setFont(new Font("SansSerif", Font.BOLD, 24));
                g.drawString(title, x + 30, y + 40);
            }
        }
    }

    static void drawSyntaxHighlighted(Graphics2D g, String line, int x, int y) {
        int currentX = x;
        Matcher m = Pattern.compile("[a-zA-Z_]\\w*|\\d+|[^a-zA-Z0-9_\\s]+|\\s+").matcher(line);
        while (m.find()) {
            String t = m.group();
            Color c = TEXT_PRIMARY;
            if (t.matches("public|void|int|for|if")) c = new Color(198, 120, 221); // pink/purple
            else if (t.matches("shellSort")) c = new Color(97, 175, 239); // blue
            else if (t.matches("ShellSort|String")) c = new Color(229, 192, 123); // yellow
            else if (t.matches("\\d+")) c = new Color(209, 154, 102); // orange
            else if (t.matches("[{}\\[\\]()=><+\\-;,\\.]")) c = new Color(171, 178, 191); // light gray
            else if (t.matches("\\s+")) c = TEXT_PRIMARY;
            
            g.setColor(c);
            g.drawString(t, currentX, y);
            currentX += g.getFontMetrics().stringWidth(t);
        }
    }

    static void renderFrame(SortEvent event, double screenShake) throws Exception {
        g.setColor(BG_COLOR);
        g.fillRect(0, 0, WIDTH, HEIGHT);
        
        // Grid background
        g.setColor(new Color(255, 255, 255, 6));
        for (int x = 0; x < WIDTH; x += 40) g.drawLine(x, 0, x, HEIGHT);
        for (int y = 0; y < HEIGHT; y += 40) g.drawLine(0, y, WIDTH, y);
        
        AffineTransform originalTransform = g.getTransform();
        if (screenShake > 0) {
            double ox = (Math.random() - 0.5) * screenShake;
            double oy = (Math.random() - 0.5) * screenShake;
            g.translate(ox, oy);
        }
        
        // Header
        drawCard(g, 40, 40, 600, 120, null, false);
        g.setColor(TEXT_PRIMARY);
        g.setFont(fontBold48);
        g.drawString("Algorithm: Shell Sort", 70, 95);
        g.setFont(fontMono26);
        g.setColor(TEXT_SECONDARY);
        g.drawString("Gap-based insertion sorting", 70, 135);
        
        // Complexity
        drawCard(g, 660, 40, 380, 120, null, false);
        g.setFont(fontMono26);
        g.setColor(TEXT_SECONDARY);
        g.drawString("Avg: ", 680, 95);
        g.setColor(ACCENT_ORANGE);
        g.drawString("depends on gap", 750, 95);
        g.setColor(TEXT_SECONDARY);
        g.drawString("Space: ", 680, 135);
        g.setColor(ACCENT_TEAL);
        g.drawString("O(1)", 780, 135);
        
        // Slices Area
        drawCard(g, 40, 180, 1000, 740, null, false);
        Shape oldClipSlices = g.getClip();
        g.setClip(new RoundRectangle2D.Float(42, 182, 996, 736, 20, 20));
        
        for(int i=0; i<10; i++) {
            if (i != event.tempValue && !(event.type == SortEvent.Type.SHIFT && event.arrayState[event.idx1] == i)) {
                drawSlice(i, sliceX[i], sliceY[i], event);
            }
        }
        if (event.type == SortEvent.Type.SHIFT && event.idx1 >= 0) {
            int movingSlice = event.arrayState[event.idx1];
            drawSlice(movingSlice, sliceX[movingSlice], sliceY[movingSlice], event);
        }
        if (event.tempValue >= 0) {
            drawSlice(event.tempValue, sliceX[event.tempValue], sliceY[event.tempValue], event);
        }
        
        // Arrow for compare
        if (event.type == SortEvent.Type.COMPARE && event.idx1 >= 0 && event.tempValue >= 0) {
            int compSlice = event.arrayState[event.idx1];
            int cx1 = (int)sliceX[compSlice] + 48;
            int cx2 = (int)sliceX[event.tempValue] + 48;
            int cy = 190;
            g.setColor(ACCENT_TEAL);
            g.setStroke(new BasicStroke(4, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 0, new float[]{10}, 0));
            g.drawLine(cx1, cy, cx2, cy);
            g.setFont(fontMono26);
            String gText = "gap = " + event.currentGap;
            int gtw = g.getFontMetrics().stringWidth(gText);
            g.drawString(gText, (cx1 + cx2)/2 - gtw/2, cy - 10);
        }
        
        g.setClip(oldClipSlices);
        
        if (currentState == State.FINAL_CHECK || currentState == State.SUCCESS || currentState == State.END_CARD) {
            String txt = currentState == State.FINAL_CHECK ? "Final sorted check..." : "Sorted successfully";
            g.setFont(fontBold32);
            int tw = g.getFontMetrics().stringWidth(txt);
            int boxW = tw + 60;
            int boxX = (WIDTH - boxW) / 2;
            int boxY = 220;
            g.setColor(new Color(0, 0, 0, 180));
            g.fillRoundRect(boxX, boxY, boxW, 60, 20, 20);
            g.setColor(currentState == State.FINAL_CHECK ? TEXT_PRIMARY : ACCENT_GREEN);
            g.drawString(txt, boxX + 30, boxY + 40);
        }
        
        // Gap Timeline
        drawCard(g, 40, 940, 1000, 160, "Gap Sequence", false);
        int[] gaps = {5, 2, 1};
        g.setFont(fontBold48);
        int gx = 40 + 310;
        for (int i=0; i<gaps.length; i++) {
            if (event.currentGap == 0) {
                g.setColor(TEXT_PRIMARY);
            } else if (gaps[i] == event.currentGap) {
                g.setColor(ACCENT_ORANGE);
            } else if (gaps[i] > event.currentGap) {
                g.setColor(new Color(100, 100, 100));
            } else {
                g.setColor(TEXT_PRIMARY);
            }
            g.drawString(String.valueOf(gaps[i]), gx, 1040);
            gx += 80;
            if (i < gaps.length - 1) {
                g.setColor(new Color(100, 100, 100));
                g.drawString("→", gx, 1035);
                gx += 80;
            }
        }
        
        // Code Panel
        int codeY = 1120;
        drawCard(g, 40, codeY, 1000, 660, "ShellSort.java", true);
        Shape oldClipCode = g.getClip();
        g.setClip(42, codeY + 62, 996, 596);
        g.setFont(fontCode);
        
        int lineY = codeY + 110;
        int lineX = 60;
        
        if (activeLine >= 0 && activeLine < codeLines.length) {
            g.setColor(new Color(255, 255, 255, 15));
            g.fillRect(42, lineY + activeLine * 32 - 24, 996, 32);
            g.setColor(ACCENT_ORANGE);
            g.fillRect(42, lineY + activeLine * 32 - 24, 4, 32);
        }
        
        for (int i = 0; i < codeLines.length; i++) {
            int currentY = lineY + i * 32;
            g.setColor(new Color(100, 100, 100));
            String num = String.format("%2d", i + 1);
            g.drawString(num, lineX, currentY);
            drawSyntaxHighlighted(g, codeLines[i], lineX + 60, currentY);
        }
        g.setClip(oldClipCode);
        
        g.setFont(fontBold32);
        g.setColor(TEXT_SECONDARY);
        String footer = "@adjisoft";
        int fw = g.getFontMetrics().stringWidth(footer);
        g.drawString(footer, (WIDTH - fw) / 2, 1860);
        
        if (currentState == State.SUCCESS || currentState == State.END_CARD) {
            for (Particle p : confetti) {
                g.setColor(p.color);
                AffineTransform oldAT = g.getTransform();
                g.translate(p.x, p.y);
                g.rotate(p.rotation);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float)p.alpha));
                if (p.type == 0) {
                    g.fillRect((int)(-p.size/2), (int)(-p.size/2), (int)p.size, (int)p.size);
                } else {
                    g.fillOval((int)(-p.size/2), (int)(-p.size/2), (int)p.size, (int)p.size);
                }
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
                g.setTransform(oldAT);
            }
        }
        
        g.setTransform(originalTransform);
        
        // Audio
        for(int s=0; s<735; s++) {
            double mixL = 0, mixR = 0;
            for(int i=activeSounds.size()-1; i>=0; i--) {
                Sound sound = activeSounds.get(i);
                double[] vals = sound.getSample(SAMPLE_RATE);
                mixL += vals[0];
                mixR += vals[1];
                if(sound.isDone()) activeSounds.remove(i);
            }
            
            double alpha = 0.8;
            mixL = alpha * mixL + (1.0 - alpha) * lastLeft;
            mixR = alpha * mixR + (1.0 - alpha) * lastRight;
            lastLeft = mixL;
            lastRight = mixR;
            
            mixL = Math.tanh(mixL);
            mixR = Math.tanh(mixR);
            
            short sl = (short)(mixL * 32767);
            short sr = (short)(mixR * 32767);
            wavWriter.writeSample(sl, sr);
        }
        
        int[] pixels = ((DataBufferInt) frameImage.getRaster().getDataBuffer()).getData();
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i];
            int idx = i * 4;
            frameBytes[idx] = (byte)(p & 0xFF);
            frameBytes[idx+1] = (byte)((p >> 8) & 0xFF);
            frameBytes[idx+2] = (byte)((p >> 16) & 0xFF);
            frameBytes[idx+3] = (byte)((p >> 24) & 0xFF);
        }
        videoOut.write(frameBytes);
    }
    
    static void drawSlice(int sliceIndex, double x, double y, SortEvent event) {
        g.drawImage(slices[sliceIndex], (int)x, (int)y, 96, 500, null);
        
        g.setColor(new Color(255, 255, 255, 30));
        g.setStroke(new BasicStroke(1));
        g.drawRect((int)x, (int)y, 96, 500);
        
        boolean isTemp = (event.tempValue == sliceIndex);
        boolean isComp1 = (event.idx1 >= 0 && event.arrayState[event.idx1] == sliceIndex && event.type == SortEvent.Type.COMPARE);
        boolean isShiftTarget = (event.idx1 >= 0 && event.arrayState[event.idx1] == sliceIndex && event.type == SortEvent.Type.SHIFT);
        boolean isChecked = checkedElements.contains(sliceIndex) || displaySortedElements.contains(sliceIndex);
        boolean isChecking = (event.type == SortEvent.Type.CHECK && 
           (event.idx1 >= 0 && event.arrayState[event.idx1] == sliceIndex || 
            event.idx2 >= 0 && event.arrayState[event.idx2] == sliceIndex));
            
        if (isTemp) {
            g.setColor(new Color(ACCENT_ORANGE.getRed(), ACCENT_ORANGE.getGreen(), ACCENT_ORANGE.getBlue(), 100));
            g.fillRect((int)x, (int)y, 96, 500);
            g.setColor(ACCENT_ORANGE);
            g.setStroke(new BasicStroke(4));
            g.drawRect((int)x, (int)y, 96, 500);
        } else if (isShiftTarget) {
            g.setColor(new Color(ACCENT_RED.getRed(), ACCENT_RED.getGreen(), ACCENT_RED.getBlue(), 120));
            g.fillRect((int)x, (int)y, 96, 500);
        } else if (isComp1 || isChecking) {
            g.setColor(new Color(ACCENT_TEAL.getRed(), ACCENT_TEAL.getGreen(), ACCENT_TEAL.getBlue(), 120));
            g.fillRect((int)x, (int)y, 96, 500);
        } else if (isChecked) {
            g.setColor(new Color(ACCENT_TEAL.getRed(), ACCENT_TEAL.getGreen(), ACCENT_TEAL.getBlue(), 60));
            g.fillRect((int)x, (int)y, 96, 500);
        }
        
        if (checkedElements.contains(sliceIndex)) {
            int cx = (int)x + 48;
            int cy = (int)y + 470;
            g.setColor(ACCENT_TEAL);
            g.setStroke(new BasicStroke(5));
            g.drawLine(cx - 12, cy, cx - 2, cy + 12);
            g.drawLine(cx - 2, cy + 12, cx + 18, cy - 12);
        }
    }
}

abstract class Sound {
    int sampleIdx = 0;
    double[] out = new double[2];
    abstract double[] getSample(int sampleRate);
    abstract boolean isDone();
    
    static double applyADSR(double t, double duration) {
        double a = 0.005, d = 0.04, s = 0.25, r = 0.08;
        if (duration < a + d + r) {
            a = duration * 0.1;
            d = duration * 0.2;
            r = duration * 0.3;
        }
        if (t < a) return t / a;
        if (t < a + d) return 1.0 - (1.0 - s) * ((t - a) / d);
        if (t < duration - r) return s;
        if (t < duration) return s * (duration - t) / r;
        return 0.0;
    }
}

class PickSound extends Sound {
    double duration = 0.15;
    double freq = 500;
    double pan;
    public PickSound(int pos) {
        pan = (pos / 9.0) * 2.0 - 1.0;
    }
    double[] getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = Math.sin(2 * Math.PI * freq * t + Math.sin(2 * Math.PI * 100 * t));
        double env = applyADSR(t, duration) * 0.3;
        double angle = (pan + 1.0) * Math.PI / 4.0;
        out[0] = wave * env * Math.cos(angle);
        out[1] = wave * env * Math.sin(angle);
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * ShellSort.SAMPLE_RATE; }
}

class CompareSound extends Sound {
    double duration;
    double freq;
    double pan;
    public CompareSound(int val, int pos, int gap) {
        duration = gap == 5 ? 0.2 : (gap == 2 ? 0.15 : 0.1);
        freq = 400 + val * 60;
        pan = (pos / 9.0) * 2.0 - 1.0;
    }
    double[] getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double fm = Math.sin(2 * Math.PI * (freq * 2.5) * t) * Math.exp(-t * 20);
        double wave = Math.sin(2 * Math.PI * freq * t + fm);
        double env = applyADSR(t, duration) * 0.4;
        double angle = (pan + 1.0) * Math.PI / 4.0;
        out[0] = wave * env * Math.cos(angle);
        out[1] = wave * env * Math.sin(angle);
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * ShellSort.SAMPLE_RATE; }
}

class ShiftSound extends Sound {
    double duration;
    double panStart, panEnd;
    public ShiftSound(int gap, int startPos, int endPos) {
        duration = gap == 5 ? 0.3 : (gap == 2 ? 0.2 : 0.15);
        panStart = (startPos / 9.0) * 2.0 - 1.0;
        panEnd = (endPos / 9.0) * 2.0 - 1.0;
    }
    double[] getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double p = t / duration;
        double freq = 300 - p * 150;
        double wave = 2.0 * Math.abs(2.0 * (freq * t - Math.floor(freq * t + 0.5))) - 1.0;
        double env = applyADSR(t, duration) * 0.3;
        double currentPan = panStart + (panEnd - panStart) * p;
        double angle = (currentPan + 1.0) * Math.PI / 4.0;
        out[0] = wave * env * Math.cos(angle);
        out[1] = wave * env * Math.sin(angle);
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * ShellSort.SAMPLE_RATE; }
}

class InsertSound extends Sound {
    double duration = 0.2;
    double freq = 200;
    double pan;
    public InsertSound(int pos) {
        pan = (pos / 9.0) * 2.0 - 1.0;
    }
    double[] getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = Math.sin(2 * Math.PI * freq * Math.exp(-t*15) * t);
        double env = applyADSR(t, duration) * 0.4;
        double angle = (pan + 1.0) * Math.PI / 4.0;
        out[0] = wave * env * Math.cos(angle);
        out[1] = wave * env * Math.sin(angle);
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * ShellSort.SAMPLE_RATE; }
}

class GapChangeSound extends Sound {
    double duration = 0.5;
    double freq;
    public GapChangeSound(int gap) {
        freq = gap == 5 ? 600 : (gap == 2 ? 400 : 250);
    }
    double[] getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double f = freq * (1.0 - Math.floor(t * 8) / 8.0);
        double wave = Math.sin(2 * Math.PI * f * t);
        double env = applyADSR(t, duration) * 0.4;
        out[0] = wave * env * 0.707;
        out[1] = wave * env * 0.707;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * ShellSort.SAMPLE_RATE; }
}

class CheckSound extends Sound {
    double duration = 0.25;
    double freq;
    public CheckSound(int idx) {
        freq = 400 + idx * 40;
    }
    double[] getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = Math.sin(2 * Math.PI * freq * t);
        double env = applyADSR(t, duration) * 0.4;
        out[0] = wave * env * 0.707;
        out[1] = wave * env * 0.707;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * ShellSort.SAMPLE_RATE; }
}

class SuccessSound extends Sound {
    double duration = 1.5;
    double[] freqs = {440, 554.37, 659.25, 880};
    double[] getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = 0;
        for(int i=0; i<freqs.length; i++) {
            double delay = i * 0.15;
            if (t > delay) {
                double tNote = t - delay;
                double noteDur = duration - delay;
                wave += Math.sin(2 * Math.PI * freqs[i] * tNote) * applyADSR(tNote, noteDur);
            }
        }
        double finalWave = (wave / freqs.length) * 0.8;
        out[0] = finalWave * 0.707;
        out[1] = finalWave * 0.707;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * ShellSort.SAMPLE_RATE; }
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
