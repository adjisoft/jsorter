import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.*;
import java.util.*;
import java.util.List;
import java.util.regex.*;
import javax.imageio.*;

public class BubbleSort {
    static final int WIDTH = 1080;
    static final int HEIGHT = 1920;
    static final int FPS = 60;
    static final int SAMPLE_RATE = 44100;
    
    static final Color BG_COLOR = new Color(18, 18, 18);
    static final Color PANEL_COLOR = new Color(30, 30, 30);
    static final Color BORDER_COLOR = new Color(45, 45, 45);
    static final Color TEXT_PRIMARY = new Color(240, 240, 240);
    static final Color TEXT_SECONDARY = new Color(160, 160, 160);
    static final Color ACCENT_RED = new Color(211, 47, 47);
    static final Color ACCENT_GREEN = new Color(67, 160, 71);
    static final Color ACCENT_BLUE = new Color(30, 136, 229);
    static final Color ACCENT_MUTED_RED = new Color(239, 83, 80);
    
    static Font fontBold32;
    static Font fontBold48;
    static Font fontMono26;
    static Font fontCode;
    
    static int[] array;
    static BufferedImage[] slices;
    
    static int displayPasses = 0;
    static int displayComparisons = 0;
    static int displaySwaps = 0;
    static Set<Integer> displaySortedElements = new HashSet<>();
    static Set<Integer> checkedElements = new HashSet<>();
    
    static Process ffmpeg;
    static BufferedOutputStream videoOut;
    static WavWriter wavWriter;
    static List<Sound> activeSounds = new ArrayList<>();
    static double lastAudioSample = 0;
    
    static BufferedImage frameImage;
    static Graphics2D g;
    static byte[] frameBytes;

    static int activeLine = -1;
    static String[] codeLines = {
        "public void bubbleSort(int[] arr) {",
        "    int n = arr.length;",
        "    for (int i = 0; i < n - 1; i++) {",
        "        for (int j = 0; j < n - i - 1; j++) {",
        "            if (arr[j] > arr[j + 1]) {",
        "                int temp = arr[j];",
        "                arr[j] = arr[j + 1];",
        "                arr[j + 1] = temp;",
        "            }",
        "        }",
        "    }",
        "}"
    };
    
    enum State {
        INTRO, SHUFFLE, SORTING, FINAL_CHECK, SUCCESS, END_CARD
    }
    static State currentState = State.INTRO;
    
    static class SortEvent {
        enum Type { IDLE, COMPARE, SWAP, PASS, CHECK, SUCCESS }
        Type type;
        int durationFrames;
        int codeLine;
        int idx1 = -1, idx2 = -1;
        int[] arrayState;
        Sound audioCue;
    }
    static List<SortEvent> timeline = new ArrayList<>();
    
    static class Particle {
        double x, y, vx, vy, rotation, rotationSpeed, size, alpha = 1.0;
        Color color;
        int type; // 0 rect, 1 circle
    }
    static List<Particle> confetti = new ArrayList<>();
    
    public static void main(String[] args) throws Exception {
        fontBold32 = new Font("SansSerif", Font.BOLD, 32);
        fontBold48 = new Font("SansSerif", Font.BOLD, 48);
        fontMono26 = new Font("Monospaced", Font.PLAIN, 26);
        fontCode = new Font("Monospaced", Font.PLAIN, 28);
        
        File imgFile = new File("cat.jpg");
        if(!imgFile.exists()) {
            System.err.println("cat.png not found!");
            return;
        }
        BufferedImage sourceImg = ImageIO.read(imgFile);
        
        BufferedImage scaledImg = new BufferedImage(960, 800, BufferedImage.TYPE_INT_ARGB);
        Graphics2D sg = scaledImg.createGraphics();
        sg.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        sg.drawImage(sourceImg, 0, 0, 960, 800, null);
        sg.dispose();
        
        slices = new BufferedImage[10];
        for(int i=0; i<10; i++) {
            slices[i] = scaledImg.getSubimage(i * 96, 0, 96, 800);
        }
        
        shuffleArray();
        
        wavWriter = new WavWriter("audio.wav");
        
        ProcessBuilder pb = new ProcessBuilder(
            "ffmpeg", "-y", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "1080x1920", "-r", "60",
            "-i", "-", "-an", "-c:v", "libx264", "-preset", "fast", "-pix_fmt", "yuv420p", "temp_video.mp4"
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
        
        runSort();
        processTimeline();
        
        videoOut.flush();
        videoOut.close();
        ffmpeg.waitFor();
        wavWriter.close();
        
        System.out.println("Muxing audio and video...");
        ProcessBuilder muxPb = new ProcessBuilder(
            "ffmpeg", "-y", "-i", "temp_video.mp4", "-i", "audio.wav", "-c:v", "copy", "-c:a", "aac", "-b:a", "128k", "output.mp4"
        );
        muxPb.redirectError(ProcessBuilder.Redirect.INHERIT);
        Process mux = muxPb.start();
        mux.waitFor();
        
        new File("temp_video.mp4").delete();
        new File("audio.wav").delete();
        System.out.println("Done! Saved as output.mp4");
    }
    
    static void shuffleArray() {
        array = new int[10];
        for(int i=0; i<10; i++) array[i] = i;
        Random rand = new Random(42);
        for (int i = 9; i > 0; i--) {
            int index = rand.nextInt(i + 1);
            int a = array[index];
            array[index] = array[i];
            array[i] = a;
        }
    }
    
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
        addEvent(SortEvent.Type.IDLE, 30, -1, -1, -1, null);
        addEvent(SortEvent.Type.IDLE, 30, 0, -1, -1, null);
        addEvent(SortEvent.Type.IDLE, 30, 1, -1, -1, null);
        
        int n = array.length;
        for (int i = 0; i < n - 1; i++) {
            addEvent(SortEvent.Type.IDLE, 20, 2, -1, -1, null);
            boolean swapped = false;
            for (int j = 0; j < n - i - 1; j++) {
                addEvent(SortEvent.Type.IDLE, 10, 3, -1, -1, null);
                
                addEvent(SortEvent.Type.COMPARE, 10, 4, j, j+1, new CompareSound(array[j]));
                if (array[j] > array[j + 1]) {
                    addEvent(SortEvent.Type.SWAP, 20, -1, j, j+1, new SwapSound());
                    int temp = array[j];
                    array[j] = array[j + 1];
                    array[j + 1] = temp;
                    swapped = true;
                }
            }
            addEvent(SortEvent.Type.PASS, 15, 2, n - i - 1, -1, new PassSound());
            if (!swapped) break;
        }
        
        addEvent(SortEvent.Type.IDLE, 30, 11, -1, -1, null);
        
        for (int i = 0; i < n - 1; i++) {
            addEvent(SortEvent.Type.CHECK, 18, -1, i, i+1, new CheckSound(i));
        }
        addEvent(SortEvent.Type.IDLE, 15, -1, -1, -1, null);
        
        addEvent(SortEvent.Type.SUCCESS, 180, -1, -1, -1, new SuccessSound());
        addEvent(SortEvent.Type.IDLE, 60, -1, -1, -1, null);
    }
    
    static void initConfetti() {
        Color[] colors = {ACCENT_RED, ACCENT_GREEN, ACCENT_BLUE, new Color(255, 193, 7), new Color(156, 39, 176)};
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
        for (int eIdx = 0; eIdx < timeline.size(); eIdx++) {
            SortEvent event = timeline.get(eIdx);
            
            if (event.audioCue != null) {
                activeSounds.add(event.audioCue);
            }
            
            for (int f = 0; f < event.durationFrames; f++) {
                if (event.type == SortEvent.Type.SWAP) {
                    if (f < 6) activeLine = 5;
                    else if (f < 13) activeLine = 6;
                    else activeLine = 7;
                } else {
                    activeLine = event.codeLine;
                }
                
                if (f == 0) {
                    if (event.type == SortEvent.Type.COMPARE) displayComparisons++;
                    if (event.type == SortEvent.Type.SWAP) displaySwaps++;
                    if (event.type == SortEvent.Type.PASS && event.idx1 >= 0) {
                        displayPasses++;
                        displaySortedElements.add(event.idx1);
                    }
                    if (event.type == SortEvent.Type.CHECK && event.idx1 == 0) {
                        for (int i = 0; i < 10; i++) displaySortedElements.add(i);
                    }
                }
                
                int comp1 = -1, comp2 = -1, swap1 = -1, swap2 = -1;
                double swapProgress = 0;
                double screenShake = 0;
                
                if (event.type == SortEvent.Type.COMPARE) {
                    comp1 = event.idx1;
                    comp2 = event.idx2;
                } else if (event.type == SortEvent.Type.SWAP) {
                    swap1 = event.idx1;
                    swap2 = event.idx2;
                    double p = (double)f / event.durationFrames;
                    swapProgress = p * p * (3 - 2 * p);
                } else if (event.type == SortEvent.Type.CHECK) {
                    comp1 = event.idx1;
                    comp2 = event.idx2;
                    if (f == event.durationFrames - 1) {
                        checkedElements.add(comp1);
                        if (comp1 == 8) checkedElements.add(comp2);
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
                
                renderFrame(event.arrayState, comp1, comp2, swap1, swap2, swapProgress, screenShake);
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
            g.setColor(new Color(24, 24, 24));
            g.fillRect(x, y, w, 60);
            g.setClip(oldClip);
            
            g.setColor(BORDER_COLOR);
            g.drawLine(x, y+60, x+w, y+60);
            
            if (isCodeEditor) {
                int dotY = y + 22;
                int dotSize = 16;
                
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
            if (t.matches("public|void|int|for|if")) c = new Color(198, 120, 221);
            else if (t.matches("bubbleSort")) c = new Color(97, 175, 239);
            else if (t.matches("BubbleSort|String")) c = new Color(229, 192, 123);
            else if (t.matches("\\d+")) c = new Color(209, 154, 102);
            else if (t.matches("[{}\\[\\]()=><+\\-;,\\.]")) c = new Color(171, 178, 191);
            else if (t.matches("\\s+")) c = TEXT_PRIMARY;
            
            g.setColor(c);
            g.drawString(t, currentX, y);
            currentX += g.getFontMetrics().stringWidth(t);
        }
    }

    static void renderFrame(int[] arrayState, int comp1, int comp2, int swap1, int swap2, double swapProgress, double screenShake) throws Exception {
        g.setColor(BG_COLOR);
        g.fillRect(0, 0, WIDTH, HEIGHT);
        
        AffineTransform originalTransform = g.getTransform();
        if (screenShake > 0) {
            double ox = (Math.random() - 0.5) * screenShake;
            double oy = (Math.random() - 0.5) * screenShake;
            g.translate(ox, oy);
        }
        
        drawCard(g, 40, 40, 1000, 120, null, false);
        g.setColor(TEXT_PRIMARY);
        g.setFont(fontBold48);
        g.drawString("Algorithm: Bubble Sort", 70, 115);
        g.setColor(ACCENT_MUTED_RED);
        String oText = "O(n²)";
        int wOText = g.getFontMetrics().stringWidth(oText);
        g.drawString(oText, 1040 - 30 - wOText, 115);
        
        drawCard(g, 40, 180, 1000, 840, null, false);
        Shape oldClipSlices = g.getClip();
        g.setClip(new RoundRectangle2D.Float(42, 182, 996, 836, 20, 20));
        
        List<Integer> drawLast = new ArrayList<>();
        if(swap1 != -1) { drawLast.add(swap1); drawLast.add(swap2); }
        for(int i=0; i<10; i++) {
            if(!drawLast.contains(i)) drawSlice(arrayState, i, comp1, comp2, swap1, swap2, swapProgress);
        }
        for(int i : drawLast) {
            drawSlice(arrayState, i, comp1, comp2, swap1, swap2, swapProgress);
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
        
        drawCard(g, 40, 1050, 480, 200, "Real-time Stats", false);
        g.setFont(fontMono26);
        int sx = 70;
        int sy = 1140;
        g.setColor(TEXT_SECONDARY);
        g.drawString("Passes:", sx, sy);
        g.setColor(TEXT_PRIMARY);
        g.drawString(String.format("%4d", displayPasses), sx + 220, sy);
        g.setColor(TEXT_SECONDARY);
        g.drawString("Comparisons:", sx, sy + 40);
        g.setColor(TEXT_PRIMARY);
        g.drawString(String.format("%4d", displayComparisons), sx + 220, sy + 40);
        g.setColor(TEXT_SECONDARY);
        g.drawString("Swaps:", sx, sy + 80);
        g.setColor(TEXT_PRIMARY);
        g.drawString(String.format("%4d", displaySwaps), sx + 220, sy + 80);
        
        drawCard(g, 560, 1050, 480, 200, "Complexity", false);
        g.setFont(fontMono26);
        int cx = 590;
        int cy = 1140;
        g.setColor(TEXT_SECONDARY);
        g.drawString("Time (Worst):", cx, cy);
        g.setColor(ACCENT_MUTED_RED);
        g.drawString("O(n²)", cx + 240, cy);
        g.setColor(TEXT_SECONDARY);
        g.drawString("Time (Best):", cx, cy + 40);
        g.setColor(ACCENT_GREEN);
        g.drawString("O(n)", cx + 240, cy + 40);
        g.setColor(TEXT_SECONDARY);
        g.drawString("Space:", cx, cy + 80);
        g.setColor(ACCENT_BLUE);
        g.drawString("O(1)", cx + 240, cy + 80);
        
        int codeY = 1280;
        drawCard(g, 40, codeY, 1000, 500, "BubbleSort.java", true);
        Shape oldClipCode = g.getClip();
        g.setClip(42, codeY + 62, 996, 436);
        g.setFont(fontCode);
        
        int lineY = codeY + 110;
        int lineX = 60;
        
        if (activeLine >= 0 && activeLine < codeLines.length) {
            g.setColor(new Color(60, 60, 60, 150));
            g.fillRect(42, lineY + activeLine * 32 - 24, 996, 32);
            g.setColor(ACCENT_MUTED_RED);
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
        
        for(int s=0; s<735; s++) {
            double mixed = 0;
            for(int i=activeSounds.size()-1; i>=0; i--) {
                Sound sound = activeSounds.get(i);
                mixed += sound.getSample(SAMPLE_RATE);
                if(sound.isDone()) activeSounds.remove(i);
            }
            
            double alpha = 0.8;
            double filtered = alpha * mixed + (1.0 - alpha) * lastAudioSample;
            lastAudioSample = filtered;
            
            filtered = Math.tanh(filtered);
            
            short sampleOut = (short)(filtered * 32767);
            wavWriter.writeSample(sampleOut);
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
    
    static void drawSlice(int[] arrayState, int i, int comp1, int comp2, int swap1, int swap2, double swapProgress) {
        int sliceIndex = arrayState[i];
        int currentX = 60 + i * 96;
        int currentY = 200;
        
        if (swap1 == i) {
            int targetX = 60 + swap2 * 96;
            currentX = (int)(currentX + (targetX - currentX) * swapProgress);
        } else if (swap2 == i) {
            int targetX = 60 + swap1 * 96;
            currentX = (int)(currentX + (targetX - currentX) * swapProgress);
        }
        
        g.drawImage(slices[sliceIndex], currentX, currentY, 96, 800, null);
        
        g.setColor(new Color(255, 255, 255, 30));
        g.setStroke(new BasicStroke(1));
        g.drawRect(currentX, currentY, 96, 800);
        
        if (comp1 == i || comp2 == i) {
            g.setColor(new Color(ACCENT_BLUE.getRed(), ACCENT_BLUE.getGreen(), ACCENT_BLUE.getBlue(), 120));
            g.fillRect(currentX, currentY, 96, 800);
        }
        if (swap1 == i || swap2 == i) {
            g.setColor(new Color(ACCENT_MUTED_RED.getRed(), ACCENT_MUTED_RED.getGreen(), ACCENT_MUTED_RED.getBlue(), 120));
            g.fillRect(currentX, currentY, 96, 800);
        }
        if ((displaySortedElements.contains(i) || checkedElements.contains(i)) && swap1 != i && swap2 != i) {
            g.setColor(new Color(ACCENT_GREEN.getRed(), ACCENT_GREEN.getGreen(), ACCENT_GREEN.getBlue(), 90));
            g.fillRect(currentX, currentY, 96, 800);
        }
        
        if (checkedElements.contains(i)) {
            int cx = currentX + 48;
            int cy = currentY + 770;
            g.setColor(ACCENT_GREEN);
            g.setStroke(new BasicStroke(5));
            g.drawLine(cx - 12, cy, cx - 2, cy + 12);
            g.drawLine(cx - 2, cy + 12, cx + 18, cy - 12);
        }
    }
}

abstract class Sound {
    int sampleIdx = 0;
    abstract double getSample(int sampleRate);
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

class CompareSound extends Sound {
    double duration = 0.1;
    double freq;
    public CompareSound(int val) { 
        freq = 300 + val * 50; 
    }
    double getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return 0;
        sampleIdx++;
        double wave = Math.sin(2 * Math.PI * freq * t);
        double tri = 2.0 * Math.abs(2.0 * (freq * t - Math.floor(freq * t + 0.5))) - 1.0;
        return (wave * 0.8 + tri * 0.2) * applyADSR(t, duration) * 0.4;
    }
    boolean isDone() { return sampleIdx >= duration * BubbleSort.SAMPLE_RATE; }
}

class SwapSound extends Sound {
    double duration = 0.15;
    double freq1 = 200, freq2 = 400;
    double getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return 0;
        sampleIdx++;
        double currentFreq = freq1 + (freq2 - freq1) * (t / duration);
        double wave = Math.sin(2 * Math.PI * currentFreq * t);
        double tri = 2.0 * Math.abs(2.0 * (currentFreq * t - Math.floor(currentFreq * t + 0.5))) - 1.0;
        return (wave * 0.7 + tri * 0.3) * applyADSR(t, duration) * 0.6;
    }
    boolean isDone() { return sampleIdx >= duration * BubbleSort.SAMPLE_RATE; }
}

class PassSound extends Sound {
    double duration = 0.25;
    double getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return 0;
        sampleIdx++;
        double w1 = Math.sin(2 * Math.PI * 300 * t);
        double w2 = Math.sin(2 * Math.PI * 375 * t);
        return ((w1 + w2) / 2.0) * applyADSR(t, duration) * 0.4;
    }
    boolean isDone() { return sampleIdx >= duration * BubbleSort.SAMPLE_RATE; }
}

class CheckSound extends Sound {
    double duration = 0.25;
    double freq;
    public CheckSound(int idx) {
        freq = 400 + idx * 40;
    }
    double getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return 0;
        sampleIdx++;
        double wave = Math.sin(2 * Math.PI * freq * t);
        return wave * applyADSR(t, duration) * 0.4;
    }
    boolean isDone() { return sampleIdx >= duration * BubbleSort.SAMPLE_RATE; }
}

class SuccessSound extends Sound {
    double duration = 1.5;
    double[] freqs = {440, 554.37, 659.25, 880};
    double getSample(int sampleRate) {
        double t = (double)sampleIdx / sampleRate;
        if (t > duration) return 0;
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
        return (wave / freqs.length) * 0.8;
    }
    boolean isDone() { return sampleIdx >= duration * BubbleSort.SAMPLE_RATE; }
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
    
    public void writeSample(short sample) throws Exception {
        fos.write(sample & 0xFF);
        fos.write((sample >> 8) & 0xFF);
        dataSize += 2;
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
        raf.writeShort(Short.reverseBytes((short)1));
        raf.writeInt(Integer.reverseBytes(44100));
        raf.writeInt(Integer.reverseBytes(44100 * 2));
        raf.writeShort(Short.reverseBytes((short)2));
        raf.writeShort(Short.reverseBytes((short)16));
        raf.writeBytes("data");
        raf.writeInt(Integer.reverseBytes(dataSize));
        raf.close();
    }
}
