import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.*;
import java.util.*;
import java.util.List;
import java.util.regex.*;
import javax.imageio.*;

public class SleepingSort {
    static final boolean DEBUG_RENDER = false;

    static final int WIDTH = 1080;
    static final int HEIGHT = 1920;
    static final int FPS = 60;
    static final int SAMPLE_RATE = 44100;

    static final Color BG_COLOR_NIGHT_TOP = new Color(0x07111f);
    static final Color BG_COLOR_NIGHT_BOT = new Color(0x101b33);
    
    static final Color BG_COLOR_DAWN_TOP = new Color(0x2a1f45);
    static final Color BG_COLOR_DAWN_BOT = new Color(0x805f66);
    
    static final Color BG_COLOR_MORN_TOP = new Color(0x6fa7d8);
    static final Color BG_COLOR_MORN_BOT = new Color(0xf4c984);
    
    static final Color BG_COLOR_SUNSET_TOP = new Color(0x3b2a59);
    static final Color BG_COLOR_SUNSET_BOT = new Color(0xe06c53);
    
    static final Color PANEL_COLOR = new Color(25, 30, 50, 150);
    static final Color BORDER_COLOR = new Color(60, 70, 110, 100);
    static final Color TEXT_PRIMARY = new Color(240, 245, 255);
    static final Color TEXT_SECONDARY = new Color(150, 170, 210);
    static final Color ACCENT = new Color(120, 190, 255);
    static final Color ACCENT_WARM = new Color(255, 220, 160);
    
    // Editor Colors
    static final Color KW_COLOR = new Color(200, 160, 230);
    static final Color STRING_COLOR = new Color(160, 230, 180);
    static final Color CLASS_COLOR = new Color(250, 210, 140);

    static Font fontBold24, fontBold32, fontBold48, fontBold72, fontCode;

    static BufferedImage catSleeping, catAwake, alienCat, alienCat2;

    static Process ffmpeg;
    static BufferedOutputStream videoOut;
    static WavWriter wavWriter;
    static List<Sound> activeSounds = new ArrayList<>();

    static BufferedImage offscreenImage, frameImage;
    static Graphics2D g;
    static byte[] frameBytes;

    static String[] codeLines = {
        "public class SleepingSort {",
        "    static void sleepSort(int[] arr) {",
        "        for (int value : arr) {",
        "            new Thread(() -> {",
        "                sleep(value * DELAY);",
        "                output(value);",
        "            }).start();",
        "        }",
        "    }",
        "}"
    };
    static String[] corruptedCodeLines = new String[codeLines.length];
    
    static int activeCodeLine = -1;
    static double currentHighlightY = 0;
    static int outputHighlightTimer = 0;

    static class TrailPoint { double x, y, life; }

    enum State {
        INTRO_NIGHT,
        MOON_TO_DAWN,
        SUNRISE,
        DAY_SORTING,
        SORTED_DAY_HOLD,
        SUNSET_CYCLE,
        NIGHT_RETURN,
        MIDNIGHT_HOLD,
        GREEN_HORROR_SHIFT,
        GLITCH_WARNING,
        ALIEN_CAT_APPEAR,
        BRUTAL_JUMPSCARE_GLITCH,
        HARD_CUT_END
    }
    static State state = State.INTRO_NIGHT;

    static List<Integer> originalValues = new ArrayList<>();
    static List<Integer> shuffledValues = new ArrayList<>();
    static List<Integer> sortedOutputValues = new ArrayList<>();

    static class SleepCard {
        int value;
        double startX, startY; 
        double endX, endY; 
        double x, y;
        boolean awake = false;
        double moveProgress = 0; 
        int wakeFrame;
        double breathePhase;
        double rotOffset;
        double wiggleTimer = 0;
        List<TrailPoint> trail = new ArrayList<>();
        
        public SleepCard(int v) { 
            this.value = v; 
            this.breathePhase = Math.random() * Math.PI * 2;
            this.rotOffset = (Math.random() - 0.5) * 0.3; 
        }
    }

    static List<SleepCard> cards = new ArrayList<>();
    static List<Particle> particles = new ArrayList<>();
    
    static double[] delayBufferL = new double[SAMPLE_RATE * 3 / 4];
    static double[] delayBufferR = new double[SAMPLE_RATE * 3 / 4];
    static int delayIdx = 0;
    
    static int globalFrameIdx = 0;

    static class Particle {
        double x, y, vx, vy, life;
        Color color;
        double size;
        int type; 
    }

    static double easeInOutSine(double t) {
        return -(Math.cos(Math.PI * t) - 1) / 2;
    }

    static double easeInOutCubic(double t) {
        return t < 0.5 ? 4 * t * t * t : 1 - Math.pow(-2 * t + 2, 3) / 2;
    }

    static double easeOutBack(double t) {
        double c1 = 1.70158;
        double c3 = c1 + 1;
        double f = t - 1;
        return 1 + c3 * Math.pow(f, 3) + c1 * Math.pow(f, 2);
    }
    
    static Color lerpColor(Color a, Color b, double t) {
        if (t < 0) t = 0; if (t > 1) t = 1;
        int r = (int) (a.getRed() + t * (b.getRed() - a.getRed()));
        int g = (int) (a.getGreen() + t * (b.getGreen() - a.getGreen()));
        int b1 = (int) (a.getBlue() + t * (b.getBlue() - a.getBlue()));
        int alpha = (int) (a.getAlpha() + t * (b.getAlpha() - a.getAlpha()));
        return new Color(r, g, b1, alpha);
    }

    static BufferedImage loadIcon(String path, Color fallback) {
        try {
            File f = new File(path);
            if (f.exists()) return ImageIO.read(f);
        } catch(Exception e) {}
        BufferedImage img = new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB);
        Graphics2D tg = img.createGraphics();
        tg.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        tg.setColor(fallback);
        tg.fillOval(20, 50, 260, 200);
        tg.setColor(Color.BLACK);
        tg.setStroke(new BasicStroke(8));
        tg.drawArc(80, 120, 40, 20, 0, -180); 
        tg.drawArc(180, 120, 40, 20, 0, -180);
        tg.dispose();
        return img;
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");

        if (!new File("alien_cat.png").exists() || !new File("alien_cat_2.png").exists()) {
            System.err.println("Missing alien cat asset.");
        }

        fontBold24 = new Font("SansSerif", Font.BOLD, 24);
        fontBold32 = new Font("SansSerif", Font.BOLD, 32);
        fontBold48 = new Font("SansSerif", Font.BOLD, 48);
        fontBold72 = new Font("SansSerif", Font.BOLD, 72);
        fontCode = new Font("Monospaced", Font.PLAIN, 28);

        catSleeping = loadIcon("cat_sleeping.png", new Color(120, 130, 180)); 
        catAwake = loadIcon("cat_eye_open.png", new Color(200, 180, 150));  
        alienCat = loadIcon("alien_cat.png", new Color(50, 200, 50));
        alienCat2 = loadIcon("alien_cat_2.png", new Color(10, 255, 10));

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

        offscreenImage = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        frameImage = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
        
        g = offscreenImage.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        frameBytes = new byte[1080 * 1920 * 4];

        buildSimulation();
        renderTimeline();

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

    static int introNightFrames = 120;
    static int moonToDawnFrames = 240;
    static int sunriseFrames = 180;
    
    static int daySortingStart;
    static int maxWakeTime;
    static int daySortingFrames;
    static int sortedDayHoldFrames = 180;
    
    static int sunsetCycleFrames = 240;
    static int nightReturnFrames = 240;
    static int midnightHoldFrames = 180;
    
    static int greenHueFrames = 60;
    static int glitchWarnFrames = 60;
    static int alienAppearFrames = 90;
    static int horrorFlashFrames = 30;
    static int hardCutFrames = 42;

    static int moonToDawnStart;
    static int sunriseStart;
    static int sortedDayHoldStart;
    static int sunsetCycleStart;
    static int nightReturnStart;
    static int midnightHoldStart;
    static int greenHueStart;
    static int glitchWarnStart;
    static int alienAppearStart;
    static int horrorFlashStart;
    static int hardCutStart;

    static void buildSimulation() {
        activeSounds.add(new AmbientDrone());

        for(int i=1; i<=10; i++) originalValues.add(i);
        shuffledValues.addAll(originalValues);
        Collections.shuffle(shuffledValues, new Random(42)); 

        moonToDawnStart = introNightFrames;
        sunriseStart = moonToDawnStart + moonToDawnFrames;
        daySortingStart = sunriseStart + sunriseFrames;
        
        int delayPerValue = 42; 
        
        double[][] pos = {
            {200, 380}, {380, 310}, {550, 290}, {750, 340}, {900, 450},
            {150, 600}, {320, 550}, {510, 530}, {700, 570}, {860, 680}
        };

        double leftPadding = 140;
        double rightPadding = 140;
        double availableWidth = WIDTH - leftPadding - rightPadding;
        double slotSpacingX = availableWidth / 4.0; 
        double outStartY1 = 780;
        double outStartY2 = 980;

        maxWakeTime = 0;
        for (int i = 0; i < 10; i++) {
            int val = shuffledValues.get(i);
            SleepCard sc = new SleepCard(val);
            
            sc.startX = pos[i][0];
            sc.startY = pos[i][1];
            sc.x = sc.startX;
            sc.y = sc.startY;
            
            int col = (val - 1) % 5;
            int row = (val - 1) / 5;
            
            sc.endX = leftPadding + col * slotSpacingX;
            sc.endY = row == 0 ? outStartY1 : outStartY2;
            
            sc.wakeFrame = daySortingStart + sc.value * delayPerValue;
            maxWakeTime = Math.max(maxWakeTime, sc.wakeFrame);
            cards.add(sc);
        }
        
        daySortingFrames = (maxWakeTime + 90) - daySortingStart;
        
        sortedDayHoldStart = daySortingStart + daySortingFrames;
        sunsetCycleStart = sortedDayHoldStart + sortedDayHoldFrames;
        nightReturnStart = sunsetCycleStart + sunsetCycleFrames;
        midnightHoldStart = nightReturnStart + nightReturnFrames;
        
        greenHueStart = midnightHoldStart + midnightHoldFrames;
        glitchWarnStart = greenHueStart + greenHueFrames;
        alienAppearStart = glitchWarnStart + glitchWarnFrames;
        horrorFlashStart = alienAppearStart + alienAppearFrames;
        hardCutStart = horrorFlashStart + horrorFlashFrames;

        for(int i=0; i<15; i++) {
            Particle c = new Particle();
            c.x = Math.random() * WIDTH;
            c.y = Math.random() * HEIGHT * 0.6;
            c.vx = 0.1 + Math.random()*0.2;
            c.vy = 0;
            c.life = 100.0;
            c.type = 3;
            c.size = 200 + Math.random()*400;
            particles.add(c);
        }
    }

    static void spawnParticles(double x, double y, int type) {
        for(int i=0; i<15; i++) {
            Particle p = new Particle();
            p.x = x + (Math.random()-0.5)*50;
            p.y = y + (Math.random()-0.5)*50;
            p.vx = (Math.random()-0.5)*3;
            p.vy = (Math.random()-0.5)*3 - (type==1 ? 2 : 0);
            p.life = 1.0;
            p.type = type;
            p.size = 5 + Math.random()*8;
            if (type == 1) p.color = ACCENT_WARM;
            else p.color = Color.WHITE;
            particles.add(p);
        }
    }

    static void spawnZzZ(double x, double y) {
        Particle p = new Particle();
        p.x = x + 20 + Math.random()*20;
        p.y = y - 20 - Math.random()*20;
        p.vx = (Math.random()-0.5)*0.5 + 0.2; 
        p.vy = -0.5 - Math.random()*0.5;
        p.life = 1.0;
        p.type = 2;
        particles.add(p);
    }

    static void updateGame(int f) {
        if (f < moonToDawnStart) {
            state = State.INTRO_NIGHT;
            activeCodeLine = 1;
            updateSleepingCards(f, false);
        } else if (f < sunriseStart) {
            state = State.MOON_TO_DAWN;
            activeCodeLine = 1;
            updateSleepingCards(f, false);
        } else if (f < daySortingStart) {
            state = State.SUNRISE;
            activeCodeLine = 1;
            if (f == sunriseStart) activeSounds.add(new MorningTone());
            updateSleepingCards(f, false);
        } else if (f < sortedDayHoldStart) {
            state = State.DAY_SORTING;
            if (outputHighlightTimer > 0) {
                activeCodeLine = 5;
                outputHighlightTimer--;
            } else {
                activeCodeLine = 4;
            }
            
            for (SleepCard c : cards) {
                if (!c.awake && f >= c.wakeFrame) {
                    c.awake = true;
                    spawnParticles(c.x, c.y, 1);
                    outputHighlightTimer = 30;
                    activeSounds.add(new WakeTone(c.value));
                    
                    if(!sortedOutputValues.contains(c.value)) {
                        sortedOutputValues.add(c.value);
                    }
                }
                
                if (c.awake && c.moveProgress < 1.0) {
                    c.moveProgress += 0.015; 
                    if (c.moveProgress >= 1.0) {
                        c.moveProgress = 1.0;
                        activeSounds.add(new SettleTone());
                        spawnParticles(c.endX, c.endY, 0); 
                    } else {
                        if (f % 3 == 0) {
                            TrailPoint tp = new TrailPoint();
                            tp.x = c.x; tp.y = c.y; tp.life = 1.0;
                            c.trail.add(tp);
                        }
                    }
                }

                if (!c.awake) {
                    if (Math.random() < 0.01) spawnZzZ(c.x + 30, c.y - 30);
                    if (Math.random() < 0.005) c.wiggleTimer = 1.0; 
                }
                
                for(int i=c.trail.size()-1; i>=0; i--) {
                    TrailPoint tp = c.trail.get(i);
                    tp.life -= 0.05;
                    if(tp.life <= 0) c.trail.remove(i);
                }
            }
            
            if (f == sortedDayHoldStart - 1) {
                activeSounds.add(new FinalChord());
                for(int i=0; i<40; i++) spawnParticles(WIDTH/2, HEIGHT/2, 1);
                
                if (sortedOutputValues.size() != 10) {
                    System.err.println("Validation Error: Output cards missing!");
                    throw new RuntimeException("Output cards missing!");
                }
                for (int i=0; i<10; i++) {
                    if (sortedOutputValues.get(i) != i + 1) {
                        System.err.println("Validation Error: Sorting failed!");
                        throw new RuntimeException("Sorting failed!");
                    }
                }
                for (int i = 0; i < cards.size(); i++) {
                    for (int j = i + 1; j < cards.size(); j++) {
                        double dist = Math.hypot(cards.get(i).endX - cards.get(j).endX, cards.get(i).endY - cards.get(j).endY);
                        if (dist < 5) {
                            System.err.println("Validation Error: Output cards overlap!");
                            throw new RuntimeException("Cards overlap!");
                        }
                    }
                }
            }
        } else if (f < sunsetCycleStart) {
            state = State.SORTED_DAY_HOLD;
            activeCodeLine = 8;
        } else if (f < nightReturnStart) {
            state = State.SUNSET_CYCLE;
            activeCodeLine = 8;
            if (f == sunsetCycleStart) activeSounds.add(new EveningTone());
            updateSleepingCards(f, true);
        } else if (f < midnightHoldStart) {
            state = State.NIGHT_RETURN;
            activeCodeLine = 8;
            updateSleepingCards(f, true);
        } else if (f < greenHueStart) {
            state = State.MIDNIGHT_HOLD;
            activeCodeLine = 8;
            if (f == midnightHoldStart) activeSounds.add(new LullabyTone());
            updateSleepingCards(f, true);
        } else if (f < glitchWarnStart) {
            state = State.GREEN_HORROR_SHIFT;
        } else if (f < alienAppearStart) {
            state = State.GLITCH_WARNING;
            if (f == glitchWarnStart) activeSounds.add(new GlitchBlips());
        } else if (f < horrorFlashStart) {
            state = State.ALIEN_CAT_APPEAR;
            if (f == alienAppearStart) {
                activeSounds.add(new HorrorSwell());
                activeSounds.add(new AlienVoice());
            }
        } else if (f < hardCutStart) {
            state = State.BRUTAL_JUMPSCARE_GLITCH;
            if (f == horrorFlashStart) {
                 activeSounds.add(new HorrorHit());
                 activeSounds.removeIf(s -> s instanceof AmbientDrone);
            }
        } else {
            state = State.HARD_CUT_END;
            if (f == hardCutStart) activeSounds.clear(); 
        }

        double horrorIntensity = 0.0;
        double glitchAmount = 0.0;

        if (state.ordinal() >= State.GREEN_HORROR_SHIFT.ordinal() && state != State.HARD_CUT_END) {
            if (state == State.GLITCH_WARNING) {
                glitchAmount = (double)(f - glitchWarnStart) / glitchWarnFrames;
                horrorIntensity = 0.3 * glitchAmount;
            } else if (state == State.ALIEN_CAT_APPEAR) {
                glitchAmount = 1.0;
                horrorIntensity = 0.6 + 0.4 * ((double)(f - alienAppearStart) / alienAppearFrames);
            } else if (state == State.BRUTAL_JUMPSCARE_GLITCH) {
                glitchAmount = 1.0;
                horrorIntensity = 1.0;
            }

            for (SleepCard c : cards) {
                c.breathePhase = 0; 
                if (Math.random() < 0.005) c.awake = true; 
            }
        }
        
        if (glitchAmount > 0) {
            for (int i=0; i<codeLines.length; i++) {
                if (corruptedCodeLines[i] == null) corruptedCodeLines[i] = codeLines[i];
                
                if (Math.random() < horrorIntensity * 0.3) {
                    StringBuilder sb = new StringBuilder(corruptedCodeLines[i]);
                    int idx = (int)(Math.random() * sb.length());
                    if (idx < sb.length() && !Character.isWhitespace(sb.charAt(idx))) {
                        String chars = "#@%?01∞";
                        sb.setCharAt(idx, chars.charAt((int)(Math.random() * chars.length())));
                    }
                    corruptedCodeLines[i] = sb.toString();
                }
            }
            if (Math.random() < horrorIntensity * 0.1) corruptedCodeLines[4] = "                alienWake();";
            if (Math.random() < horrorIntensity * 0.1) corruptedCodeLines[5] = "                sortByDream();";
            if (Math.random() < horrorIntensity * 0.1) corruptedCodeLines[6] = "                Thread.sleep(FOREVER);";
            if (Math.random() < horrorIntensity * 0.1) corruptedCodeLines[7] = "                return NIGHTMARE;";
            
            if (Math.random() < horrorIntensity) activeCodeLine = (int)(Math.random() * codeLines.length);
        }

        if (Math.random() < 0.08 && (state.ordinal() < State.SUNRISE.ordinal() || state.ordinal() >= State.NIGHT_RETURN.ordinal())) {
            Particle star = new Particle();
            star.x = Math.random() * WIDTH;
            star.y = Math.random() * HEIGHT;
            star.vx = -0.1 - Math.random()*0.1;
            star.vy = -0.05 - Math.random()*0.1;
            star.life = 1.5;
            star.type = 0;
            star.size = 2 + Math.random()*3;
            star.color = new Color(255, 255, 255, 100);
            particles.add(star);
        }
        if (Math.random() < 0.05 && (state.ordinal() >= State.SUNRISE.ordinal() && state.ordinal() < State.NIGHT_RETURN.ordinal())) { 
            Particle firefly = new Particle();
            firefly.x = Math.random() * WIDTH;
            firefly.y = 400 + Math.random() * 600;
            firefly.vx = (Math.random()-0.5)*1.5;
            firefly.vy = (Math.random()-0.5)*1.5;
            firefly.life = 1.0;
            firefly.type = 4;
            firefly.size = 4 + Math.random()*4;
            firefly.color = ACCENT_WARM;
            particles.add(firefly);
        }

        for(int i=particles.size()-1; i>=0; i--) {
            Particle p = particles.get(i);
            
            if (state.ordinal() < State.GREEN_HORROR_SHIFT.ordinal() || p.type == 1) { 
                p.x += p.vx; p.y += p.vy;
            }
            
            if (p.type == 3) {
                if (p.x > WIDTH + p.size) p.x = -p.size;
            } else if (p.type == 4) {
                p.vx += (Math.random()-0.5)*0.2;
                p.vy += (Math.random()-0.5)*0.2;
                p.life -= 0.005;
                if (p.life <= 0) particles.remove(i);
            } else {
                p.life -= (p.type==0 ? 0.005 : (p.type==2 ? 0.01 : 0.02));
                if (p.life <= 0) particles.remove(i);
            }
        }
    }

    static void updateSleepingCards(int f, boolean returnPhase) {
        for (SleepCard c : cards) {
            if (returnPhase) {
                if (f % 4 == 0) {
                    TrailPoint tp = new TrailPoint();
                    tp.x = c.x; tp.y = c.y; tp.life = 1.0;
                    c.trail.add(tp);
                }
            }
            if (Math.random() < 0.01) spawnZzZ(c.x + 30, c.y - 30);
            if (Math.random() < 0.005) c.wiggleTimer = 1.0; 
            
            for(int i=c.trail.size()-1; i>=0; i--) {
                TrailPoint tp = c.trail.get(i);
                tp.life -= 0.05;
                if(tp.life <= 0) c.trail.remove(i);
            }
        }
    }

    static void drawSyntaxHighlighted(Graphics2D g, String line, int x, int y) {
        int cx = x;
        Matcher m = Pattern.compile("[a-zA-Z_]\\w*|\\d+(?:\\.\\d+)?|[^a-zA-Z0-9_\\s\"]+|\"[^\"]*\"|\\s+").matcher(line);
        while (m.find()) {
            String t = m.group();
            Color c = TEXT_PRIMARY;
            if (t.matches("public|class|static|void|int|for|new")) c = KW_COLOR;
            else if (t.matches("SleepingSort|Thread|System|String")) c = CLASS_COLOR;
            else if (t.matches("sleepSort|start|sleep|output")) c = ACCENT;
            else if (t.matches("\\d+(?:\\.\\d+)?")) c = ACCENT_WARM;
            else if (t.matches("[{}\\[\\]()=><+\\-;,\\.!]+")) c = TEXT_SECONDARY;
            g.setColor(c);
            g.drawString(t, cx, y);
            cx += g.getFontMetrics().stringWidth(t);
        }
    }

    static void drawRoundedPanel(int x, int y, int w, int h, String title) {
        g.setColor(PANEL_COLOR);
        g.fillRoundRect(x, y, w, h, 30, 30);
        g.setColor(BORDER_COLOR);
        g.setStroke(new BasicStroke(3));
        g.drawRoundRect(x, y, w, h, 30, 30);
        
        if (title != null) {
            g.setColor(new Color(40, 45, 70, 100));
            g.fillRoundRect(x+2, y+2, w-4, 45, 30, 30);
            g.fillRect(x+2, y+20, w-4, 27);
            g.setColor(BORDER_COLOR);
            g.drawLine(x, y+47, x+w, y+47);
            
            g.setColor(new Color(255, 80, 80)); g.fillOval(x + 20, y + 17, 14, 14);
            g.setColor(new Color(255, 200, 80)); g.fillOval(x + 45, y + 17, 14, 14);
            g.setColor(new Color(80, 220, 100)); g.fillOval(x + 70, y + 17, 14, 14);
            
            g.setColor(TEXT_PRIMARY);
            g.setFont(fontBold24);
            g.drawString(title, x + 110, y + 33);
        }
    }

    static void renderFrame(int f) throws Exception {
        Color topColor = BG_COLOR_NIGHT_TOP;
        Color botColor = BG_COLOR_NIGHT_BOT;
        double moonProg = 0.0;
        double sunProg = 0.0;
        double starsAlpha = 1.0;
        
        if (state == State.INTRO_NIGHT) {
            moonProg = 0.0;
        } else if (state == State.MOON_TO_DAWN) {
            moonProg = easeInOutSine((double)(f - moonToDawnStart) / moonToDawnFrames);
            double t = moonProg;
            topColor = lerpColor(BG_COLOR_NIGHT_TOP, BG_COLOR_DAWN_TOP, t);
            botColor = lerpColor(BG_COLOR_NIGHT_BOT, BG_COLOR_DAWN_BOT, t);
        } else if (state == State.SUNRISE) {
            moonProg = 1.0;
            double t = easeInOutSine((double)(f - sunriseStart) / sunriseFrames);
            sunProg = t * 0.3; // Sun rising to first position
            topColor = lerpColor(BG_COLOR_DAWN_TOP, BG_COLOR_MORN_TOP, t);
            botColor = lerpColor(BG_COLOR_DAWN_BOT, BG_COLOR_MORN_BOT, t);
            starsAlpha = 1.0 - t;
        } else if (state == State.DAY_SORTING || state == State.SORTED_DAY_HOLD) {
            moonProg = 1.0; starsAlpha = 0.0;
            double sortingProg = (double)(f - daySortingStart) / (daySortingFrames + sortedDayHoldFrames);
            sunProg = 0.3 + sortingProg * 0.4; // Sun stays up, moves slightly across
            topColor = BG_COLOR_MORN_TOP; botColor = BG_COLOR_MORN_BOT;
        } else if (state == State.SUNSET_CYCLE) {
            moonProg = 1.0; starsAlpha = 0.0;
            double t = easeInOutSine((double)(f - sunsetCycleStart) / sunsetCycleFrames);
            sunProg = 0.7 + t * 0.3; // Sun moves to edge
            topColor = lerpColor(BG_COLOR_MORN_TOP, BG_COLOR_SUNSET_TOP, t);
            botColor = lerpColor(BG_COLOR_MORN_BOT, BG_COLOR_SUNSET_BOT, t);
        } else if (state == State.NIGHT_RETURN) {
            sunProg = 1.0; 
            double t = easeInOutSine((double)(f - nightReturnStart) / nightReturnFrames);
            moonProg = 1.0 - t; // Moon returns from edge
            starsAlpha = t;
            topColor = lerpColor(BG_COLOR_SUNSET_TOP, BG_COLOR_NIGHT_TOP, t);
            botColor = lerpColor(BG_COLOR_SUNSET_BOT, BG_COLOR_NIGHT_BOT, t);
        } else if (state.ordinal() >= State.MIDNIGHT_HOLD.ordinal()) {
            moonProg = 0.0; sunProg = 1.0; starsAlpha = 1.0;
            topColor = BG_COLOR_NIGHT_TOP; botColor = BG_COLOR_NIGHT_BOT;
        }

        GradientPaint gp = new GradientPaint(0, 0, topColor, 0, HEIGHT, botColor);
        g.setPaint(gp);
        g.fillRect(0, 0, WIDTH, HEIGHT);

        if (state.ordinal() >= State.GREEN_HORROR_SHIFT.ordinal() && state != State.HARD_CUT_END) {
            double hProg = 1.0;
            if (state == State.GREEN_HORROR_SHIFT) hProg = (double)(f - greenHueStart) / greenHueFrames;
            g.setColor(new Color(0, (int)(150 * hProg), 0, (int)(80 * hProg)));
            g.fillRect(0, 0, WIDTH, HEIGHT);
        }

        // Draw Moon
        if (moonProg < 1.0) {
            double arcPhase = Math.PI - (moonProg * Math.PI); // moves right to left? No, let's just make it move nicely
            // Moon should start offscreen right and end at offscreen left during nightReturn? 
            // Wait: 0.0 is center/left. 1.0 is far right offscreen.
            double mx = 100 + moonProg * (WIDTH + 200);
            double my = 200 + Math.sin(moonProg * Math.PI) * -100;
            
            if (state.ordinal() >= State.GREEN_HORROR_SHIFT.ordinal()) {
                g.setColor(new Color(100, 255, 100, 40));
                g.fillOval((int)mx - 100, (int)my - 100, 260, 260);
                g.setColor(new Color(150, 255, 150));
            } else {
                g.setColor(new Color(255, 255, 255, 40));
                g.fillOval((int)mx - 80, (int)my - 80, 220, 220);
                g.setColor(new Color(250, 250, 240));
            }
            g.fillOval((int)mx - 30, (int)my - 30, 120, 120);
            // Crater
            g.setColor(new Color(0,0,0, 20));
            g.fillOval((int)mx, (int)my + 10, 30, 30);
            g.fillOval((int)mx + 40, (int)my + 30, 20, 20);
        }

        // Draw Sun
        if (sunProg > 0 && sunProg < 1.0) {
            double sx = -100 + sunProg * (WIDTH + 200); // 0 is left offscreen, 1.0 is right offscreen
            double sy = 250 + Math.sin(sunProg * Math.PI) * -150;
            g.setColor(new Color(255, 200, 100, 80));
            g.fillOval((int)sx - 120, (int)sy - 120, 320, 320);
            g.setColor(new Color(255, 230, 150, 100));
            g.fillOval((int)sx - 60, (int)sy - 60, 200, 200);
            g.setColor(new Color(255, 250, 200));
            g.fillOval((int)sx - 40, (int)sy - 40, 160, 160);
        }

        for (Particle p : particles) {
            if (p.type == 0) {
                double a = (Math.sin(p.life * Math.PI) * 0.5 + 0.5) * starsAlpha;
                if (state.ordinal() >= State.GREEN_HORROR_SHIFT.ordinal() && Math.random() < 0.2) a *= 0.2; // flicker
                g.setColor(new Color(255, 255, 255, (int)(a * 150)));
                g.fillOval((int)p.x, (int)p.y, (int)p.size, (int)p.size);
            } else if (p.type == 3) {
                g.setColor(new Color(200, 210, 255, 12));
                g.fillRoundRect((int)p.x, (int)p.y, (int)p.size, (int)(p.size*0.4), 100, 100);
            } else if (p.type == 2) {
                if (state.ordinal() >= State.DAY_SORTING.ordinal() && state.ordinal() < State.NIGHT_RETURN.ordinal()) continue; // No Zzz during day if awake, but cards logic handles Zzz
                g.setColor(new Color(255, 255, 255, (int)(Math.min(1.0, p.life)*200)));
                g.setFont(fontBold24);
                g.drawString("Z", (int)p.x, (int)p.y);
            } else if (p.type == 4) {
                double a = Math.sin(p.life * Math.PI) * 0.5 + 0.5;
                g.setColor(new Color(255, 220, 150, (int)(a * 200)));
                g.fillOval((int)p.x, (int)p.y, (int)p.size, (int)p.size);
            } else {
                g.setColor(new Color(p.color.getRed(), p.color.getGreen(), p.color.getBlue(), (int)(Math.min(1.0, p.life)*255)));
                g.fillOval((int)p.x, (int)p.y, (int)p.size, (int)p.size);
            }
        }

        for(int i=0; i<10; i++) {
            g.setColor(new Color(200, 210, 255, 20));
            int col = i % 5;
            int row = i / 5;
            double px = 140 + col * ( (WIDTH - 280) / 4.0 );
            double py = row == 0 ? 780 : 980;
            g.fillRoundRect((int)px - 60, (int)py + 20, 120, 30, 40, 40);
        }

        if (state == State.ALIEN_CAT_APPEAR) {
            double prog = (double)(f - alienAppearStart) / alienAppearFrames;
            int alpha = (int)(Math.min(1.0, prog * 2) * 255);
            
            boolean flash2 = prog > 0.8 && (f % 8 < 3);
            BufferedImage img = flash2 ? alienCat2 : alienCat;
            if (img != null) {
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha / 255f));
                double scale = 0.6 + (prog * 0.3);
                if (flash2) scale = 1.4;
                
                int iw = (int)(800 * scale);
                int ih = (int)(800 * scale);
                g.drawImage(img, (WIDTH - iw)/2, 200 - (int)(scale*100), iw, ih, null);
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1.0f));
            }
        }

        for (SleepCard c : cards) {
            if (state == State.SORTED_DAY_HOLD) {
                c.x = c.endX; c.y = c.endY; c.awake = true; 
            } else if (state == State.SUNSET_CYCLE || state == State.NIGHT_RETURN) {
                double prog = (double)(f - sunsetCycleStart) / (sunsetCycleFrames + nightReturnFrames);
                double ease = easeInOutCubic(prog);
                c.x = c.endX + (c.startX - c.endX) * ease;
                c.y = c.endY + (c.startY - c.endY) * ease + Math.sin(ease * Math.PI) * -150;
                c.awake = false;
            } else if (state.ordinal() >= State.MIDNIGHT_HOLD.ordinal()) {
                c.x = c.startX; c.y = c.startY; c.awake = false;
            } else if (state == State.DAY_SORTING) {
                double ease = easeOutBack(c.moveProgress); 
                c.x = c.startX + (c.endX - c.startX) * ease;
                c.y = c.startY + (c.endY - c.startY) * ease + Math.sin(ease * Math.PI) * -150;
            } else {
                c.x = c.startX; c.y = c.startY; c.awake = false;
            }
            
            c.x = Math.max(50, Math.min(WIDTH - 140 - 50, c.x));
            c.y = Math.max(50, Math.min(1150 - 160 - 50, c.y));

            if (!c.trail.isEmpty()) {
                g.setColor(new Color(255, 255, 255, 80));
                for (TrailPoint tp : c.trail) {
                    int ts = (int)(tp.life * 10);
                    g.fillOval((int)tp.x - ts/2, (int)tp.y - ts/2, ts, ts);
                }
            }

            c.breathePhase += 0.03;
            double breatheScale = (!c.awake) ? (1.0 + Math.sin(c.breathePhase) * 0.04) : 1.0;
            double breatheY = (!c.awake) ? Math.sin(c.breathePhase) * 5 : 0;
            
            if (c.wiggleTimer > 0) c.wiggleTimer -= 0.05;

            double focusScale = 1.0;
            if (f >= c.wakeFrame && f < c.wakeFrame + 30 && state == State.DAY_SORTING) {
                double t = (f - c.wakeFrame) / 30.0;
                focusScale = 1.0 + Math.sin(t * Math.PI) * 0.15;
            }

            AffineTransform oldT = g.getTransform();
            g.translate(c.x, c.y + breatheY);
            
            double rot = c.rotOffset;
            if (state == State.DAY_SORTING) {
                rot *= (1.0 - easeInOutCubic(Math.min(1.0, c.moveProgress)));
            } else if (state == State.SORTED_DAY_HOLD) {
                rot = 0;
            } else if (state == State.SUNSET_CYCLE || state == State.NIGHT_RETURN) {
                double prog = (double)(f - sunsetCycleStart) / (sunsetCycleFrames + nightReturnFrames);
                rot = c.rotOffset * easeInOutCubic(prog);
            } else if (state.ordinal() >= State.MIDNIGHT_HOLD.ordinal()) {
                rot = c.rotOffset;
            } else {
                rot = c.rotOffset;
            }
            
            if (!c.awake && c.wiggleTimer > 0) {
                rot += Math.sin(c.wiggleTimer * Math.PI * 4) * 0.05;
            }
            g.rotate(rot);
            g.scale(breatheScale * focusScale, breatheScale * focusScale);

            boolean isMoved = (state == State.SORTED_DAY_HOLD || (state == State.DAY_SORTING && c.moveProgress >= 1.0));

            if (!isMoved) {
                g.setColor(new Color(0, 0, 0, 40));
                g.fillOval(-50, 10, 100, 30); 
                
                if (!c.awake) {
                    g.setColor(new Color(180, 190, 220, 200)); 
                    g.fillRoundRect(-60, -20, 120, 60, 40, 40);
                    g.fillOval(-40, -40, 50, 50);
                    g.fillOval(-10, -30, 60, 60);
                }
            }

            BufferedImage img = c.awake ? catAwake : catSleeping;
            if (state.ordinal() >= State.GREEN_HORROR_SHIFT.ordinal() && Math.random() < 0.05) {
                img = alienCat;
            }
            
            double stretchY = 1.0;
            if (state == State.DAY_SORTING && c.awake && c.moveProgress < 1.0) stretchY = 1.1;
            
            int iw = 140; 
            int ih = (int)(140 * stretchY);
            if (img != null) {
                g.drawImage(img, -iw/2, -ih/2 - 10, iw, ih, null);
            }

            g.setColor(new Color(30, 35, 60, 230));
            g.fillRoundRect(-25, 40, 50, 25, 12, 12);
            g.setColor(c.awake ? ACCENT_WARM : BORDER_COLOR);
            g.setStroke(new BasicStroke(2));
            g.drawRoundRect(-25, 40, 50, 25, 12, 12);
            
            g.setColor(TEXT_PRIMARY);
            g.setFont(fontBold24);
            String vstr = "" + c.value;
            if (state.ordinal() >= State.GLITCH_WARNING.ordinal() && Math.random() < 0.1) vstr = "?!";
            g.drawString(vstr, -g.getFontMetrics().stringWidth(vstr)/2, 59);

            g.setTransform(oldT);
        }

        int codeY = 1200;
        int codeH = 550;
        drawRoundedPanel(60, codeY, 960, codeH, "SleepingSort.java");
        
        int bodyY = codeY + 48;
        int bodyH = codeH - 48;
        Shape oldClip = g.getClip();
        g.setClip(new Rectangle(60, bodyY, 960, bodyH));
        
        g.setFont(fontCode);
        
        int targetY = bodyY + 18 + activeCodeLine*40;
        if (currentHighlightY == 0) currentHighlightY = targetY;
        currentHighlightY += (targetY - currentHighlightY) * 0.15;
        
        g.setColor(new Color(255, 255, 255, 10)); 
        g.fillRect(63, (int)currentHighlightY, 954, 40);
        g.setColor(new Color(ACCENT.getRed(), ACCENT.getGreen(), ACCENT.getBlue(), 150)); 
        g.fillRect(63, (int)currentHighlightY, 4, 40);

        int lineY = bodyY + 18 + 28; 
        for(int i=0; i<codeLines.length; i++) {
            g.setColor(new Color(100, 110, 130));
            g.drawString(String.format("%2d", i+1), 60 + 28, lineY + i*40);
            
            String lineToDraw = codeLines[i];
            if (state.ordinal() >= State.GLITCH_WARNING.ordinal() && state != State.HARD_CUT_END && corruptedCodeLines[i] != null) {
                lineToDraw = corruptedCodeLines[i];
            }
            drawSyntaxHighlighted(g, lineToDraw, 60 + 28 + 70, lineY + i*40);
        }
        
        g.setClip(oldClip);

        if (f < introNightFrames) {
            double alpha = 1.0;
            if (f > introNightFrames - 30) {
                alpha = 1.0 - (f - (introNightFrames - 30)) / 30.0;
            }
            g.setColor(new Color(0, 0, 0, (int)(100 * alpha)));
            g.fillRect(0,0,WIDTH,HEIGHT);
            
            g.setColor(new Color(TEXT_PRIMARY.getRed(), TEXT_PRIMARY.getGreen(), TEXT_PRIMARY.getBlue(), (int)(255 * alpha)));
            g.setFont(fontBold72);
            String t1 = "Sleeping Sort";
            g.drawString(t1, (WIDTH - g.getFontMetrics().stringWidth(t1))/2, 900);
            
            g.setColor(new Color(ACCENT.getRed(), ACCENT.getGreen(), ACCENT.getBlue(), (int)(255 * alpha)));
            g.setFont(fontBold32);
            String t2 = "The algorithm that sorts by taking a nap.";
            g.drawString(t2, (WIDTH - g.getFontMetrics().stringWidth(t2))/2, 980);
        } else if (state.ordinal() >= State.SORTED_DAY_HOLD.ordinal() && state.ordinal() < State.BRUTAL_JUMPSCARE_GLITCH.ordinal()) {
            double alpha = 1.0;
            if (state == State.SUNSET_CYCLE) {
                alpha = 1.0 - (double)(f - sunsetCycleStart) / sunsetCycleFrames;
            } else if (state.ordinal() >= State.NIGHT_RETURN.ordinal()) {
                alpha = 0.0;
            }
            if (alpha > 0) {
                g.setColor(new Color(ACCENT_WARM.getRed(), ACCENT_WARM.getGreen(), ACCENT_WARM.getBlue(), (int)(255 * alpha)));
                g.setFont(fontBold48);
                String t1 = "Sorted by wake-up time";
                g.drawString(t1, (WIDTH - g.getFontMetrics().stringWidth(t1))/2, 1100);
                
                g.setColor(new Color(TEXT_SECONDARY.getRed(), TEXT_SECONDARY.getGreen(), TEXT_SECONDARY.getBlue(), (int)(255 * alpha)));
                g.setFont(fontBold32);
                String t2 = "1 wakes first. 10 sleeps longest.";
                g.drawString(t2, (WIDTH - g.getFontMetrics().stringWidth(t2))/2, 1160);
            }
        }

        if (state == State.BRUTAL_JUMPSCARE_GLITCH) {
            int localF = f - horrorFlashStart;
            if (localF < 3) {
                g.setColor(Color.WHITE); g.fillRect(0,0,WIDTH,HEIGHT);
            } else if (localF < 6) {
                g.setColor(new Color(0, 255, 0)); g.fillRect(0,0,WIDTH,HEIGHT);
            } else if (localF < 9) {
                g.setColor(Color.BLACK); g.fillRect(0,0,WIDTH,HEIGHT);
            } else if (localF < 24) {
                g.setColor(Color.BLACK); g.fillRect(0,0,WIDTH,HEIGHT);
                int sx = (int)((Math.random() - 0.5) * 80);
                int sy = (int)((Math.random() - 0.5) * 80);
                if (alienCat2 != null) g.drawImage(alienCat2, sx - 100, sy + 100, WIDTH + 200, WIDTH + 200, null);
                
                String[] texts = {"WAKE-UP TIME FAILED", "THREAD NEVER SLEPT", "DO NOT WAKE THE LAST CAT"};
                int textIdx = (localF / 4) % texts.length;
                String t = texts[textIdx];
                g.setFont(fontBold48);
                g.setColor(Color.BLACK);
                int tw = g.getFontMetrics().stringWidth(t);
                g.drawString(t, (WIDTH-tw)/2 + 5, HEIGHT/2 + 5);
                g.setColor(Color.WHITE);
                g.drawString(t, (WIDTH-tw)/2, HEIGHT/2);
            } else {
                g.setColor(Color.BLACK); g.fillRect(0,0,WIDTH,HEIGHT);
            }
        }

        if (DEBUG_RENDER && state.ordinal() >= State.SORTED_DAY_HOLD.ordinal()) {
            g.setFont(fontBold24);
            g.setColor(new Color(255, 100, 100));
            for (SleepCard c : cards) {
                if (c.awake) {
                    g.drawString("[value=" + c.value + "]", (int)c.x - 40, (int)c.y - 100);
                }
            }
        }

        g.setFont(fontBold32);
        g.setColor(TEXT_SECONDARY);
        String footer = "@adjisoft";
        g.drawString(footer, (WIDTH - g.getFontMetrics().stringWidth(footer))/2, 1860);

        // --- GLITCH / OUTPUT POST PROCESSING ---
        int[] srcPixels = ((DataBufferInt) offscreenImage.getRaster().getDataBuffer()).getData();
        int[] destPixels = ((DataBufferInt) frameImage.getRaster().getDataBuffer()).getData();

        if (state == State.HARD_CUT_END) {
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, WIDTH, HEIGHT);
            g.setColor(Color.WHITE);
            g.setFont(fontBold32);
            String txt = "@adjisoft";
            g.drawString(txt, (WIDTH - g.getFontMetrics().stringWidth(txt))/2, HEIGHT/2);
            System.arraycopy(((DataBufferInt) offscreenImage.getRaster().getDataBuffer()).getData(), 0, destPixels, 0, srcPixels.length);
        } else {
            double horrorIntensity = 0.0;
            double glitchAmount = 0.0;

            if (state.ordinal() >= State.GREEN_HORROR_SHIFT.ordinal() && state != State.HARD_CUT_END) {
                if (state == State.GREEN_HORROR_SHIFT) {
                    horrorIntensity = 0.0;
                } else if (state == State.GLITCH_WARNING) {
                    glitchAmount = (double)(f - glitchWarnStart) / glitchWarnFrames;
                    horrorIntensity = 0.3 * glitchAmount;
                } else if (state == State.ALIEN_CAT_APPEAR) {
                    glitchAmount = 1.0;
                    horrorIntensity = 0.6 + 0.4 * ((double)(f - alienAppearStart) / alienAppearFrames);
                } else if (state == State.BRUTAL_JUMPSCARE_GLITCH) {
                    glitchAmount = 1.0;
                    horrorIntensity = 1.0;
                }
            }

            int baseOffset = (int)(horrorIntensity * 80);
            boolean doGlitch = (glitchAmount > 0 && Math.random() < horrorIntensity * 0.9);
            boolean invert = (glitchAmount > 0.8 && Math.random() < 0.2);

            int offsetR = doGlitch ? -baseOffset - (int)(Math.random() * 40) : 0;
            int offsetB = doGlitch ? baseOffset + (int)(Math.random() * 40) : 0;
            
            int sliceY1 = doGlitch ? (int)(Math.random() * HEIGHT) : -1;
            int sliceY2 = sliceY1 + (int)(Math.random() * 200 * Math.max(0.1, horrorIntensity));
            int sliceShift = (int)((Math.random() - 0.5) * 300 * Math.max(0.1, horrorIntensity));

            int jitterX = (glitchAmount > 0 && Math.random() < horrorIntensity) ? (int)((Math.random() - 0.5) * 80 * horrorIntensity) : 0;
            int jitterY = (glitchAmount > 0 && Math.random() < horrorIntensity) ? (int)((Math.random() - 0.5) * 80 * horrorIntensity) : 0;

            for (int y = 0; y < HEIGHT; y++) {
                int shift = (y >= sliceY1 && y < sliceY2) ? sliceShift : 0;
                boolean scanline = (y % 4 < 2) && (horrorIntensity > 0.5);
                
                for (int x = 0; x < WIDTH; x++) {
                    int srcX = x - shift - jitterX;
                    int srcY = y - jitterY;
                    
                    if (srcX < 0) srcX += WIDTH;
                    if (srcX >= WIDTH) srcX -= WIDTH;
                    if (srcY < 0) srcY += HEIGHT;
                    if (srcY >= HEIGHT) srcY -= HEIGHT;
                    
                    int pSrc = srcPixels[srcY * WIDTH + srcX];
                    
                    int rX = doGlitch ? srcX - offsetR : srcX;
                    while (rX < 0) rX += WIDTH; while (rX >= WIDTH) rX -= WIDTH;
                    int bX = doGlitch ? srcX - offsetB : srcX;
                    while (bX < 0) bX += WIDTH; while (bX >= WIDTH) bX -= WIDTH;
                    
                    int pR = srcPixels[srcY * WIDTH + rX];
                    int pB = srcPixels[srcY * WIDTH + bX];
                    
                    int r = (pR >> 16) & 0xFF;
                    int gPx = (pSrc >> 8) & 0xFF;
                    int b = pB & 0xFF;
                    
                    if (invert) {
                        r = 255 - r; gPx = 255 - gPx; b = 255 - b;
                    }
                    if (scanline) {
                        r -= (r >> 2); gPx -= (gPx >> 2); b -= (b >> 2);
                    }
                    destPixels[y * WIDTH + x] = 0xFF000000 | (r << 16) | (gPx << 8) | b;
                }
            }
        }

        for(int s=0; s<735; s++) {
            double mixL = 0, mixR = 0;

            for(int i=activeSounds.size()-1; i>=0; i--) {
                Sound sound = activeSounds.get(i);
                double[] vals = sound.getSample(SAMPLE_RATE);
                mixL += vals[0];
                mixR += vals[1];
                if(sound.isDone()) activeSounds.remove(i);
            }
            
            double dL = delayBufferL[delayIdx];
            double dR = delayBufferR[delayIdx];
            mixL += dL * 0.35;
            mixR += dR * 0.35;
            delayBufferL[delayIdx] = mixL;
            delayBufferR[delayIdx] = mixR;
            delayIdx = (delayIdx + 1) % delayBufferL.length;

            mixL = Math.tanh(mixL * 0.8) * 0.9;
            mixR = Math.tanh(mixR * 0.8) * 0.9;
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

    static void renderTimeline() throws Exception {
        int totalFrames = hardCutStart + hardCutFrames;
        for (int f = 0; f < totalFrames; f++) {
            updateGame(f);
            renderFrame(f);
            globalFrameIdx++;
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
}

class AmbientDrone extends Sound {
    double duration = 999.0;
    double[] chords = {
        293.66, 329.63, 349.23, 440.00, 
        233.08, 293.66, 349.23, 440.00, 
        349.23, 440.00, 523.25, 659.25, 
        261.63, 329.63, 392.00, 523.25  
    };
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        
        double loopT = t % 19.5;
        
        double pitchMod = 1.0;
        double subRumble = 0.0;
        
        if (SleepingSort.state.ordinal() >= SleepingSort.State.GREEN_HORROR_SHIFT.ordinal()) { 
            double prog = (double)(SleepingSort.globalFrameIdx - SleepingSort.greenHueStart) / (60 * 3.5);
            if (prog > 1.0) prog = 1.0;
            pitchMod = 1.0 - (prog * 0.85); 
            subRumble = Math.sin(2 * Math.PI * 35 * t) * prog * 0.3;
        }
        
        int chordIdx = (int)(loopT / 4.0) % 4; 
        int base = chordIdx * 4;
        
        double wave = 0;
        for (int i=0; i<4; i++) {
            double f = chords[base + i] / 2.0; 
            double phase = loopT * f * pitchMod; 
            wave += Math.sin(2 * Math.PI * phase) * 0.25;
            double tri = 2 * Math.abs(2 * (phase - Math.floor(phase + 0.5))) - 1;
            wave += tri * 0.05;
        }
        
        double lfo = 0.7 + Math.sin(loopT * Math.PI * 0.5 * pitchMod) * 0.3;
        double env = 0.05 * lfo;
        
        if (t < 0.1) env *= (t / 0.1); 
        
        out[0] = wave * env + subRumble; 
        out[1] = wave * env + subRumble;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * SleepingSort.SAMPLE_RATE; }
}

class MorningTone extends Sound {
    double duration = 5.0;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = Math.sin(2 * Math.PI * 523.25 * t) * 0.5 + Math.sin(2 * Math.PI * 659.25 * t) * 0.3;
        double env = applyEnvelope(t, duration, 1.0, 1.0, 0.5, 3.0) * 0.1;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * SleepingSort.SAMPLE_RATE; }
}

class EveningTone extends Sound {
    double duration = 5.0;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = Math.sin(2 * Math.PI * 392.00 * t) * 0.5 + Math.sin(2 * Math.PI * 440.00 * t) * 0.3;
        double env = applyEnvelope(t, duration, 1.0, 1.0, 0.5, 3.0) * 0.1;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * SleepingSort.SAMPLE_RATE; }
}

class WakeTone extends Sound {
    double duration = 3.0;
    int value;
    double[] scale = {
        0, 880.00, 783.99, 698.46, 587.33, 523.25, 440.00, 392.00, 349.23, 293.66, 261.63
    };
    public WakeTone(int value) { this.value = value; }
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double baseFreq = scale[value];
        
        double vib = Math.sin(2 * Math.PI * 6.0 * t) * 0.005;
        double instPhase = t + vib * t;
        
        double sine = Math.sin(2 * Math.PI * baseFreq * instPhase);
        double tri = 2 * Math.abs(2 * (instPhase * baseFreq - Math.floor(instPhase * baseFreq + 0.5))) - 1;
        
        double wave = sine * 0.7 + tri * 0.3;
        double env = applyEnvelope(t, duration, 0.01, 0.5, 0.2, 1.0) * 0.15;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * SleepingSort.SAMPLE_RATE; }
}

class SettleTone extends Sound {
    double duration = 0.5;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = Math.sin(2 * Math.PI * 1200 * t) * Math.exp(-t * 20);
        double env = applyEnvelope(t, duration, 0.005, 0.1, 0.0, 0.1) * 0.02;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * SleepingSort.SAMPLE_RATE; }
}

class FinalChord extends Sound {
    double duration = 5.0;
    double[] freqs = {174.61, 220.00, 261.63, 329.63, 392.00}; 
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        double wave = 0;
        for(double f : freqs) {
            double vib = Math.sin(2 * Math.PI * 4.0 * t) * 0.003;
            wave += Math.sin(2 * Math.PI * f * (t + vib * t));
        }
        wave /= freqs.length;
        double env = applyEnvelope(t, duration, 0.2, 1.0, 0.7, 3.0) * 0.25;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * SleepingSort.SAMPLE_RATE; }
}

class LullabyTone extends Sound {
    double duration = 3.0;
    double[] notes = {880.00, 783.99, 698.46, 587.33}; 
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        
        double wave = 0;
        for(int i=0; i<4; i++) {
            double noteTime = t - (i * 0.4);
            if (noteTime > 0 && noteTime < 2.0) {
                double f = notes[i];
                double s = Math.sin(2 * Math.PI * f * noteTime);
                double e = applyEnvelope(noteTime, 2.0, 0.1, 0.5, 0.2, 1.0);
                wave += s * e;
            }
        }
        
        double env = 0.1;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * SleepingSort.SAMPLE_RATE; }
}

class GlitchBlips extends Sound {
    double duration = 2.5;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        
        double wave = 0;
        if (Math.random() < 0.2 && (int)(t * 15) % 2 == 0) {
            wave = (Math.random() - 0.5) * 0.9;
        }
        double rep = (t * 10) % 1.0;
        double click = Math.sin(2 * Math.PI * 2000 * rep) * Math.exp(rep * 10 - 10);
        wave += click * 0.3;
        
        double env = applyEnvelope(t, duration, 0.1, 0, 1.0, 0.5) * 0.5;
        out[0] = wave * env; out[1] = wave * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * SleepingSort.SAMPLE_RATE; }
}

class HorrorSwell extends Sound {
    double duration = 1.5;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        
        double env = Math.pow(t / duration, 3); 
        double noiseL = (Math.random() - 0.5) * env * 0.5;
        double noiseR = (Math.random() - 0.5) * env * 0.5;
        
        double pitchMod = 1.0 - (t / duration) * 0.5;
        double bass = Math.sin(2 * Math.PI * 55 * pitchMod * t) * env;
        double chord = Math.sin(2 * Math.PI * 150 * pitchMod * t) + Math.sin(2 * Math.PI * 157 * pitchMod * t);
        
        double wave = (noiseL + bass * 1.5 + chord * 0.3 * env) * 0.6;
        if (Math.random() < 0.1) wave *= -1; 
        
        out[0] = Math.tanh(wave * 2.0);
        out[1] = Math.tanh((noiseR + bass * 1.5 + chord * 0.3 * env) * 1.2);
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * SleepingSort.SAMPLE_RATE; }
}

class HorrorHit extends Sound {
    double duration = 1.2;
    double stutterBuffer = 0;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        
        double bass = Math.sin(2 * Math.PI * (80 * Math.exp(-t * 15)) * t);
        double dist = Math.tanh(bass * 50.0) * 0.8;
        
        double noise = (Math.random() - 0.5) * Math.exp(-t * 20);
        double click = (t < 0.05) ? (Math.random() - 0.5) * 2.0 : 0;
        
        double wave = dist + noise + click;
        
        if (sampleIdx % 3000 < 800 && t < 0.8) {
            wave = stutterBuffer;
        } else {
            stutterBuffer = wave;
        }
        
        double env = (t < 1.1) ? applyEnvelope(t, 1.1, 0.0, 0.2, 0.3, 0.8) : 0;
        
        out[0] = Math.tanh(wave * 2.5) * env;
        out[1] = Math.tanh(wave * 2.5) * env;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * SleepingSort.SAMPLE_RATE; }
}

class AlienVoice extends Sound {
    double duration = 1.5;
    double[] getSample(int sr) {
        double t = (double)sampleIdx / sr;
        if (t > duration) return new double[]{0,0};
        sampleIdx++;
        
        double gibberishRate = 10.0 + Math.sin(t * 5.0) * 5.0;
        double basePitch = 120 + Math.sin(t * 8.0) * 40;
        
        double fm = Math.sin(2 * Math.PI * (basePitch * 2.5) * t) * (1.0 + Math.sin(t * gibberishRate));
        double wave = Math.sin(2 * Math.PI * basePitch * (t + fm * 0.002));
        
        wave *= Math.sin(2 * Math.PI * 40 * t); 
        
        if (Math.random() < 0.15 && (t * 20) % 1.0 < 0.3) {
            wave = (Math.random() - 0.5); 
        }

        double env = applyEnvelope(t, duration, 0.1, 0.5, 0.8, 0.2);
        out[0] = Math.tanh(wave * 2.0) * env * 0.3;
        out[1] = Math.tanh(wave * 2.0) * env * 0.3;
        return out;
    }
    boolean isDone() { return sampleIdx >= duration * SleepingSort.SAMPLE_RATE; }
}
