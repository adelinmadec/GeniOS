package genios.desktop;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.*;
import javax.swing.filechooser.FileSystemView;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.awt.datatransfer.*;
import java.io.*;
import javax.sound.sampled.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.text.DecimalFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.stream.Collectors;

/**
 * GeniOS native Java desktop.
 * Replaces the HTML implementations of the desktop shell, file explorer,
 * basic file viewer, settings and MDC application manager. HTML/CSS/JS
 * remains supported inside installed .MDC applications.
 */
public final class GeniOSDesktop {
    private static Color BG = new Color(5, 10, 20);
    private static Color PANEL = new Color(11, 20, 36);
    private static Color PANEL2 = new Color(15, 31, 52);
    private static Color CYAN = new Color(56, 189, 248);
    private static Color TEXT = new Color(230, 242, 255);
    private static final Color MUTED_TEXT = new Color(150, 175, 200);
    private static String activeTheme = "dark";
    private static final Path ROOT = Paths.get("/opt/genios");
    private static final Path HOME = Paths.get(System.getenv().getOrDefault("HOME", "/opt/genios/Users"));
    private static final Path APPS = ROOT.resolve("Applications");
    private static final class WallpaperDesktop extends JDesktopPane {
        private Image wallpaper;
        WallpaperDesktop() { setOpaque(true); setBackground(BG); setDoubleBuffered(true); }
        void setWallpaper(Path imagePath) throws IOException {
            BufferedImage loaded = javax.imageio.ImageIO.read(imagePath.toFile());
            if (loaded == null || loaded.getWidth() < 1 || loaded.getHeight() < 1)
                throw new IOException("Format d'image non pris en charge.");
            wallpaper = loaded;
            revalidate();
            repaint();
        }
        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g=(Graphics2D)graphics.create();
            int w=getWidth(),h=getHeight();
            if(wallpaper==null) {
                g.setPaint(new GradientPaint(0,0,new Color(4,9,22),w,h,new Color(10,17,34)));
                g.fillRect(0,0,w,h);
            } else {
                // Always paint the complete desktop bounds first. This prevents
                // uncovered/green framebuffer strips when the VM changes mode.
                g.setColor(BG);
                g.fillRect(0,0,w,h);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.setRenderingHint(RenderingHints.KEY_RENDERING,RenderingHints.VALUE_RENDER_QUALITY);
                int iw=wallpaper.getWidth(this),ih=wallpaper.getHeight(this);
                if(iw>0&&ih>0&&w>0&&h>0) {
                    // Cover the entire available screen while preserving the image ratio.
                    double scale=Math.max((double)w/iw,(double)h/ih);
                    int dw=(int)Math.ceil(iw*scale),dh=(int)Math.ceil(ih*scale);
                    g.drawImage(wallpaper,(w-dw)/2,(h-dh)/2,dw,dh,this);
                }
            }
            // Preserve the selected wallpaper without drawing desktop branding over it.
            g.dispose();
        }
    }

    private final JFrame frame;
    private final WallpaperDesktop desktop;
    private final JPanel taskApps;
    private JPanel activeDock;
    private final Map<String,Path> bundledImageCache = new HashMap<>();
    private final Set<String> bundledImageMisses = new HashSet<>();
    private final Map<String,ImageIcon> fileIconCache = new HashMap<>();
    private JLabel clockLabel;
    private javax.swing.Timer dockAnimation;
    private float dockGlowProgress;
    private final Map<String,JInternalFrame> windows;
    private List<Path> clipboardPaths;
    private boolean clipboardCut;
    private long windowSequence = 0;
    private int desktopIconSize = 48;
    private String desktopSort = "name";
    private static volatile boolean desktopReady;
    private static volatile boolean uiSoundsEnabled = true;
    private static volatile long lastScrollSoundNanos = 0L;
    private static final java.util.concurrent.ExecutorService UI_SOUND_QUEUE =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "GeniOS-UI-Sounds");
                t.setDaemon(true);
                return t;
            });

    // Do not construct Swing components in field initializers. Those initializers
    // run before the constructor body and hid the exact failure point in QEMU.
    // Keep each heavyweight AWT creation separately observable in the boot log.
    private GeniOSDesktop() {
        System.out.println("[GENIOS_DESKTOP_DIAG] Constructor entered");
        System.out.flush();

        System.out.println("[GENIOS_DESKTOP_DIAG] Creating main JFrame");
        System.out.flush();
        frame = new JFrame("GeniOS Nebula");
        System.out.println("[GENIOS_DESKTOP_DIAG] Main JFrame constructed");
        System.out.flush();

        System.out.println("[GENIOS_DESKTOP_DIAG] Creating desktop pane");
        System.out.flush();
        desktop = new WallpaperDesktop();
        System.out.println("[GENIOS_DESKTOP_DIAG] Desktop pane constructed");
        System.out.flush();

        System.out.println("[GENIOS_DESKTOP_DIAG] Creating task application panel");
        System.out.flush();
        taskApps = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 5));
        System.out.println("[GENIOS_DESKTOP_DIAG] Task application panel constructed");
        System.out.flush();

        windows = new LinkedHashMap<>();
        clipboardPaths = new ArrayList<>();
        clipboardCut = false;
        System.out.println("[GENIOS_DESKTOP_DIAG] Constructor completed");
        System.out.flush();
    }

    public static void main(String[] args) {
        if (args.length > 0 && "--self-test".equals(args[0])) {
            try { Class.forName("javax.swing.JDesktopPane"); Class.forName("java.nio.file.Files");
                System.out.println("GeniOS Java desktop runtime: OK"); return;
            } catch (ClassNotFoundException ex) { ex.printStackTrace(); System.exit(1); }
        }
        System.out.println("[GENIOS_DESKTOP] JVM main démarré; DISPLAY=" + System.getenv("DISPLAY"));
        System.out.flush();
        // AWT can block while connecting to X11 or loading native/font libraries.
        // A daemon watchdog preserves the complete Java thread stacks in the boot log.
        Thread awtWatchdog = new Thread(() -> {
            try { Thread.sleep(12000); } catch (InterruptedException ignored) { return; }
            if (!desktopReady) {
                System.err.println("[GENIOS_DESKTOP_DIAG] Bureau non affiché après 12 secondes; dump des threads AWT/JVM");
                for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
                    System.err.println("[GENIOS_DESKTOP_DIAG] THREAD " + entry.getKey().getName()
                            + " state=" + entry.getKey().getState());
                    for (StackTraceElement frame : entry.getValue()) System.err.println("    at " + frame);
                }
                System.err.flush();
            }
        }, "GeniOS-AWT-Watchdog");
        awtWatchdog.setDaemon(true);
        awtWatchdog.start();
        try {
            System.out.println("[GENIOS_DESKTOP] Environnement headless=" + GraphicsEnvironment.isHeadless());
            System.out.flush();
            System.out.println("[GENIOS_DESKTOP] Initialisation explicite du Toolkit AWT");
            System.out.flush();
            Toolkit toolkit = Toolkit.getDefaultToolkit();
            System.out.println("[GENIOS_DESKTOP] GENIOS_AWT_TOOLKIT_READY: " + toolkit.getClass().getName());
            System.out.flush();
            System.out.println("[GENIOS_DESKTOP] Soumission de la tâche à l'EventQueue");
            System.out.flush();
            SwingUtilities.invokeLater(() -> {
                try {
                    System.out.println("[GENIOS_DESKTOP] GENIOS_EVENT_QUEUE_ACTIVE: Event Dispatch Thread actif");
                    System.out.flush();
                    new GeniOSDesktop().start();
                } catch (Throwable error) {
                    System.err.println("[GENIOS_DESKTOP] ERREUR pendant la création du bureau");
                    error.printStackTrace(System.err);
                    System.err.flush();
                }
            });
            System.out.println("[GENIOS_DESKTOP] GENIOS_EVENT_QUEUE_SUBMITTED");
            System.out.flush();
        } catch (Throwable error) {
            System.err.println("[GENIOS_DESKTOP] ERREUR au démarrage de Swing/AWT");
            error.printStackTrace(System.err);
            System.err.flush();
            System.exit(1);
        }
    }

    private void start() {
        BootSplash splash = new BootSplash();
        splash.setVisible(true);
        System.out.println("[GENIOS_DESKTOP] Initialisation de la fenêtre principale");
        System.out.flush();
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            UIManager.put("Panel.background", BG);
            UIManager.put("OptionPane.background", PANEL);
            UIManager.put("OptionPane.messageForeground", TEXT);
            UIManager.put("TabbedPane.background", PANEL);
            UIManager.put("TabbedPane.foreground", TEXT);
            UIManager.put("TabbedPane.selected", PANEL2);
            UIManager.put("ScrollBar.thumb", new Color(74, 95, 145));
            UIManager.put("ScrollBar.track", BG);
            UIManager.put("TextField.background", PANEL);
            UIManager.put("TextField.foreground", TEXT);
            UIManager.put("TextField.caretForeground", CYAN);
            UIManager.put("List.background", PANEL);
            UIManager.put("List.foreground", TEXT);
            UIManager.put("Table.background", PANEL);
            UIManager.put("Table.foreground", TEXT);
            UIManager.put("Button.background", PANEL2);
            UIManager.put("Button.foreground", TEXT);
            UIManager.put("Button.select", new Color(38, 75, 112));
            UIManager.put("Menu.background", PANEL);
            UIManager.put("Menu.foreground", TEXT);
            UIManager.put("MenuItem.background", PANEL);
            UIManager.put("MenuItem.foreground", TEXT);
        } catch (Exception error) {
            System.err.println("[GENIOS_DESKTOP] Thème Nebula indisponible: " + error);
        }
        loadThemePreference();
        applyTheme(activeTheme, false);
        loadUIFont();
        loadUiSoundSetting();
        installUiScrollSounds();
        // Alt+F4 must close the active application window, never PID 1's desktop.
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { closeActiveWindowOrShowLauncher(); }
        });
        frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_F4, InputEvent.ALT_DOWN_MASK), "genios-close-active");
        frame.getRootPane().getActionMap().put("genios-close-active", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { closeActiveWindowOrShowLauncher(); }
        });
        installKeyboardShortcuts();
        frame.setUndecorated(true);
        frame.setBackground(BG);
        desktop.setBackground(BG);
        desktop.setDragMode(JDesktopPane.OUTLINE_DRAG_MODE);
        desktop.setDoubleBuffered(true);
        desktop.setOpaque(true);
        installDesktopContextMenu();
        desktop.setLayout(null);
        installDesktopDropTarget();
        // Live sessions expose only the system installer; no app shortcuts or user files.
        if (!isLiveSession()) loadDesktopEntries();
        JPanel rootPanel=new JPanel(new BorderLayout());
        rootPanel.setOpaque(true);
        rootPanel.setBackground(BG);
        rootPanel.add(desktop,BorderLayout.CENTER);
        rootPanel.add(buildTaskbar(),BorderLayout.SOUTH);
        frame.setContentPane(rootPanel);
        System.out.println("[GENIOS_DESKTOP] Composants créés; affichage de la fenêtre");
        System.out.flush();
        frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
        frame.setVisible(true);
        QuickSettingsPanel.install(desktop, frame);
        splash.dispose();
        System.out.println("[GENIOS_DESKTOP] Swing interface visible");
        desktopReady = true;
        System.out.flush();
        Path wallpaperConfig = ROOT.resolve("Settings/wallpaper.path");
        try {
            if (Files.isRegularFile(wallpaperConfig)) {
                desktop.setWallpaper(Paths.get(Files.readString(wallpaperConfig, StandardCharsets.UTF_8).trim()));
            } else {
                Path bundledWallpaper = findBundledWallpaper();
                if (bundledWallpaper != null) desktop.setWallpaper(bundledWallpaper);
            }
        } catch (Exception ex) {
            System.err.println("[WALLPAPER] Chargement impossible : " + ex.getMessage());
            Path bundledWallpaper=findBundledWallpaper();
            if(bundledWallpaper!=null)try{desktop.setWallpaper(bundledWallpaper);}catch(IOException ignored){}
        }
        if (isLiveSession()) {
            addDesktopIcon("⬇", "Installer GeniOS", this::launchSystemInstaller);
            System.out.println("[GENIOS_DESKTOP] Session Live : bureau limité à Installer GeniOS");
        }
        SwingUtilities.invokeLater(() -> {
            if (GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().isFullScreenSupported()) {
                frame.getGraphicsConfiguration().getDevice().setFullScreenWindow(frame);
            }
        });
        new javax.swing.Timer(1000, e -> updateClock()).start();
    }

    private void loadUIFont(){
        try{
            Path file=ROOT.resolve("Settings/font.txt");
            if(Files.isRegularFile(file)){
                String[] values=Files.readString(file,StandardCharsets.UTF_8).trim().split(",",2);
                if(values.length==2)applyUIFont(new Font(values[0],Font.PLAIN,Math.max(10,Math.min(24,Integer.parseInt(values[1])))));
            }
        }catch(Exception ignored){}
    }

    private JLayeredPane buildTaskbar() {
        JPanel dock = new JPanel(new BorderLayout(12, 0)) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g=(Graphics2D)graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                int w=getWidth(),h=getHeight();
                java.awt.geom.Path2D shape=new java.awt.geom.Path2D.Float();
                int dockWidth=Math.min(900,Math.max(320,w-36));
                int left=(w-dockWidth)/2, right=left+dockWidth;
                shape.moveTo(left,h-1); shape.lineTo(left,h-38);
                shape.curveTo(left,h-78,left+90,5,w/2,2);
                shape.curveTo(right-90,5,right,h-78,right,h-38);
                shape.lineTo(right,h-1); shape.closePath();
                g.setPaint(new GradientPaint(0,0,new Color(9,13,32,248),0,h,new Color(2,7,18,252)));
                g.fill(shape);
                if(dockGlowProgress>0f && h>0){
                    float radius=Math.max(35f,Math.max(w,h)*0.48f*dockGlowProgress);
                    g.setComposite(AlphaComposite.SrcAtop);
                    g.setPaint(new RadialGradientPaint(new Point2D.Float(w/2f,h),radius,
                            new float[]{0f,0.55f,1f},
                            new Color[]{new Color(110,220,255,(int)(150*dockGlowProgress)),
                                    new Color(150,65,255,(int)(85*dockGlowProgress)),
                                    new Color(70,120,255,0)}));
                    g.fill(shape);
                    g.setComposite(AlphaComposite.SrcOver);
                }
                g.setStroke(new BasicStroke(2.2f));
                g.setColor(new Color(176,74,255,205)); g.draw(shape);
                g.setColor(new Color(65,190,255,55)); g.drawArc(w/2-90, h-70,180,120,8,164);
                g.dispose();
            }
        };
        dock.setOpaque(false);
        activeDock = dock;
        dock.setBorder(new EmptyBorder(28,28,8,28));
        dock.setPreferredSize(new Dimension(10,0));
        dock.setVisible(false);

        JButton settings= dockSideButton("⚙","Paramètres");
        settings.addActionListener(e->openSettings());
        dock.add(settings,BorderLayout.WEST);

        JPanel icons=new JPanel(null) {
            @Override public Dimension getPreferredSize() {
                int count=getComponentCount();
                return new Dimension(Math.max(760, count*86+70),104);
            }
        };
        icons.setOpaque(false);
        List<Object[]> entries=new ArrayList<>();
        entries.add(new Object[]{"▰","Fichiers",(Runnable)()->openExplorer(HOME),"folder"});
        entries.add(new Object[]{"◇","Applications MDC",(Runnable)this::openMdcManager,"appmanager"});
        entries.add(new Object[]{"▤","Documents",(Runnable)()->openExplorer(HOME.resolve("Documents")),"document"});
        entries.add(new Object[]{"⬇","Téléchargements",(Runnable)()->openExplorer(HOME.resolve("Downloads")),"download"});
        entries.add(new Object[]{"▱","Images",(Runnable)()->openExplorer(HOME.resolve("Pictures")),"photo"});
        entries.add(new Object[]{"♫","Musique",(Runnable)()->openExplorer(HOME.resolve("Music")),"music"});
        entries.add(new Object[]{"▶","Vidéos",(Runnable)()->openExplorer(HOME.resolve("Videos")),"video"});
        entries.add(new Object[]{"⌘","Terminal",(Runnable)this::openTerminal,"terminal"});
        entries.add(new Object[]{"🎮","Manettes",(Runnable)this::openGamepadSettings,"android"});
        // Installed .MDC apps are real dock entries; mdc.png is only the generic fallback.
        try(DirectoryStream<Path> packages=Files.newDirectoryStream(APPS,"*.MDC")) {
            for(Path pkg:packages) {
                String appName=pkg.getFileName().toString().replaceFirst("(?i)\\.MDC$","");
                entries.add(new Object[]{"◇",appName,(Runnable)()->launchMdc(pkg), "mdc"});
            }
        } catch(IOException ex) {
            System.err.println("[DOCK] Lecture des applications MDC impossible: "+ex.getMessage());
        }
        for(Object[] entry:entries) {
            String label=(String)entry[1];
            JButton icon=dockIconButton((String)entry[0],label);
            ImageIcon appIcon=loadDockEntryIcon(label,(String)entry[3]);
            if(appIcon!=null) icon.setIcon(appIcon);
            icon.setText("");
            icon.addActionListener(e->((Runnable)entry[2]).run());
            installAppDragSource(icon,label);
            icons.add(icon);
        }
        Runnable layoutArc=()->{
            int count=icons.getComponentCount(), width=Math.max(760,count*86+70);
            icons.setPreferredSize(new Dimension(width,104));
            for(int i=0;i<count;i++){
                Component component=icons.getComponent(i);
                int x=28+i*86;
                double t=count<=1?0.5:(double)i/(count-1);
                int y=24-(int)Math.round(Math.sin(t*Math.PI)*19);
                component.setBounds(x,y,66,72);
            }
            icons.revalidate(); icons.repaint();
        };
        icons.addComponentListener(new ComponentAdapter(){@Override public void componentResized(ComponentEvent e){layoutArc.run();}});
        layoutArc.run();
        JScrollPane scroll=new JScrollPane(icons,ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED);
        scroll.setOpaque(false); scroll.getViewport().setOpaque(false);
        scroll.setBorder(null); scroll.getViewport().setScrollMode(JViewport.BLIT_SCROLL_MODE);
        scroll.setPreferredSize(new Dimension(760,104));
        JScrollBar horizontal=scroll.getHorizontalScrollBar();
        MouseWheelListener wheel=e->{
            int amount=Math.max(45,e.getUnitsToScroll()*34);
            horizontal.setValue(horizontal.getValue()+amount);
            e.consume();
        };
        final int[] dragX={-1},dragValue={0};
        MouseAdapter dragScroll=new MouseAdapter(){
            @Override public void mousePressed(MouseEvent e){dragX[0]=e.getX();dragValue[0]=horizontal.getValue();}
            @Override public void mouseDragged(MouseEvent e){if(dragX[0]>=0)horizontal.setValue(dragValue[0]+dragX[0]-e.getX());}
            @Override public void mouseReleased(MouseEvent e){dragX[0]=-1;}
        };
        scroll.getViewport().addMouseListener(dragScroll);
        scroll.getViewport().addMouseMotionListener(dragScroll);
        scroll.addMouseWheelListener(wheel);
        scroll.getViewport().addMouseWheelListener(wheel);
        icons.addMouseWheelListener(wheel);
        InputMap keys=scroll.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        ActionMap actions=scroll.getActionMap();
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT,0),"dock-right");
        keys.put(KeyStroke.getKeyStroke(KeyEvent.VK_LEFT,0),"dock-left");
        actions.put("dock-right",new AbstractAction(){public void actionPerformed(ActionEvent e){horizontal.setValue(horizontal.getValue()+100);}});
        actions.put("dock-left",new AbstractAction(){public void actionPerformed(ActionEvent e){horizontal.setValue(horizontal.getValue()-100);}});
        dock.add(scroll,BorderLayout.CENTER);

        JButton power=dockSideButton("⏻","Alimentation");
        power.addActionListener(e->showPowerMenu(power));
        dock.add(power,BorderLayout.EAST);

        JPanel lower=new JPanel(new BorderLayout()); 
        // Paint an intentional dark taskbar surface instead of exposing any
        // green/default panel color from the underlying desktop.
        lower.setOpaque(true);
        lower.setBackground(new Color(5,10,20,248));
        lower.setPreferredSize(new Dimension(1,40));
        // The launcher floats above the taskbar and overlaps its upper edge.
        LauncherButton launcher=new LauncherButton();
        launcher.setToolTipText("Afficher / masquer le dock des applications");
        launcher.addActionListener(e->animateNebulaDock(dock,launcher));
        JPanel leftTray = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        leftTray.setOpaque(false);
        clockLabel = new JLabel();
        clockLabel.setForeground(TEXT);
        clockLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        clockLabel.setBorder(new EmptyBorder(0, 18, 12, 8));
        leftTray.add(new JLabel("✦ "));
        leftTray.add(clockLabel);
        lower.add(leftTray, BorderLayout.WEST);

        JPanel rightTray = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        rightTray.setOpaque(false);
        JLabel wifiStatus = new JLabel("⌁");
        wifiStatus.setToolTipText("Réseau et Wi-Fi — état du système");
        JLabel bluetoothStatus = new JLabel("ᛒ");
        bluetoothStatus.setToolTipText("Bluetooth — état du système");
        JLabel audioStatus = new JLabel("◖");
        audioStatus.setToolTipText("Audio");
        JLabel batteryStatus = new JLabel(readBatteryStatus());
        batteryStatus.setToolTipText("Batterie — si disponible");
        for (JLabel statusIcon : List.of(wifiStatus, bluetoothStatus, audioStatus, batteryStatus)) {
            statusIcon.setForeground(TEXT);
            statusIcon.setFont(new Font("SansSerif", Font.BOLD, 14));
            rightTray.add(statusIcon);
        }
        rightTray.setBorder(new EmptyBorder(0, 0, 12, 18));
        lower.add(rightTray, BorderLayout.EAST);
        // A JLayeredPane has no layout manager: every child must be positioned
        // explicitly. Keep a solid Nebula background and run the same layout once
        // immediately, not only after the first resize event (which can be missed
        // during JFrame maximize/full-screen transitions in VirtualBox).
        JLayeredPane whole=new JLayeredPane() {
            @Override protected void paintComponent(Graphics graphics) {
                super.paintComponent(graphics);
                graphics.setColor(new Color(5,10,20,255));
                graphics.fillRect(0,0,getWidth(),getHeight());
            }
        };
        whole.setLayout(null);
        whole.setOpaque(true);
        whole.setBackground(new Color(5,10,20,255));
        whole.setDoubleBuffered(true);
        whole.setPreferredSize(new Dimension(1,124));
        whole.add(dock,JLayeredPane.DEFAULT_LAYER);
        whole.add(lower,JLayeredPane.PALETTE_LAYER);
        whole.add(launcher,JLayeredPane.DRAG_LAYER);
        Runnable layoutTaskbar=()->{
            int w=whole.getWidth(), h=whole.getHeight();
            if(w<=0 || h<=0) return;
            int barH=Math.min(40,h);
            // Keep the half-dome proportional on small and large displays.
            int launcherW=Math.max(56,Math.min(92,Math.round(w*0.075f)));
            int launcherH=Math.max(42,Math.min(70,Math.round(h*0.085f)));
            lower.setBounds(0,h-barH,w,barH);
            dock.setBounds(0,0,w,Math.max(0,h-barH));
            launcher.setBounds((w-launcherW)/2,Math.max(0,h-barH-(launcherH/2)),launcherW,launcherH);
            whole.setLayer(dock,JLayeredPane.DEFAULT_LAYER);
            whole.setLayer(lower,JLayeredPane.PALETTE_LAYER);
            whole.setLayer(launcher,JLayeredPane.DRAG_LAYER);
            lower.repaint(); dock.repaint(); launcher.repaint();
        };
        whole.addComponentListener(new ComponentAdapter(){
            @Override public void componentResized(ComponentEvent e){layoutTaskbar.run();}
            @Override public void componentShown(ComponentEvent e){layoutTaskbar.run();}
        });
        SwingUtilities.invokeLater(layoutTaskbar);
        return whole;
    }

    private static Path uiSoundSettingPath() {
        return ROOT.resolve("Settings").resolve("ui-sounds.txt");
    }

    private static void loadUiSoundSetting() {
        try {
            Path setting = uiSoundSettingPath();
            if (Files.isRegularFile(setting)) {
                uiSoundsEnabled = Boolean.parseBoolean(Files.readString(setting, StandardCharsets.UTF_8).trim());
            }
        } catch (Exception ignored) { uiSoundsEnabled = true; }
    }

    private static void setUiSoundsEnabled(boolean enabled) {
        uiSoundsEnabled = enabled;
        try {
            Files.createDirectories(uiSoundSettingPath().getParent());
            Files.writeString(uiSoundSettingPath(), Boolean.toString(enabled) + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException ignored) { }
        if (enabled) playUiSound(0);
    }

    // Tiny synthesized interface sounds: no external audio files or network needed.
    // Effects are rendered off the Swing EDT and fail silently if no audio device exists.
    private static void playUiSound(int effect) {
        if (!uiSoundsEnabled) return;
        if (effect == 2) {
            long now = System.nanoTime();
            if (now - lastScrollSoundNanos < 115_000_000L) return;
            lastScrollSoundNanos = now;
        }
        try {
            UI_SOUND_QUEUE.execute(() -> {
                if (!uiSoundsEnabled) return;
                AudioFormat format = new AudioFormat(44100f, 16, 1, true, false);
                int durationMs = effect == 1 ? 125 : effect == 2 ? 24 : 48;
                int samples = 44100 * durationMs / 1000;
                byte[] pcm = new byte[samples * 2];
                for (int i = 0; i < samples; i++) {
                    double progress = (double)i / Math.max(1, samples - 1);
                    double frequency = effect == 1 ? 520.0 + 420.0 * progress
                            : effect == 2 ? 410.0 : 760.0 - 150.0 * progress;
                    double envelope = Math.min(1.0, i / 180.0)
                            * Math.min(1.0, (samples - i) / 420.0);
                    double wave = Math.sin(2.0 * Math.PI * frequency * i / 44100.0);
                    short value = (short)(wave * envelope * (effect == 2 ? 900.0 : 2100.0));
                    pcm[i * 2] = (byte)(value & 0xff);
                    pcm[i * 2 + 1] = (byte)((value >>> 8) & 0xff);
                }
                try (SourceDataLine line = AudioSystem.getSourceDataLine(format)) {
                    line.open(format, pcm.length);
                    line.start();
                    line.write(pcm, 0, pcm.length);
                    line.drain();
                } catch (Exception ignored) {
                    // Headless builds and machines without an available sound device remain usable.
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    static void playUiInteractionSound(int effect) {
        playUiSound(effect);
    }

    private void installUiScrollSounds() {
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (event instanceof MouseWheelEvent && ((MouseWheelEvent)event).getScrollAmount() > 0) {
                playUiSound(2);
            } else if (event instanceof MouseEvent mouse && mouse.getID() == MouseEvent.MOUSE_PRESSED
                    && mouse.getSource() instanceof Component component
                    && (component instanceof AbstractButton || component instanceof JComboBox<?>
                        || component instanceof JSlider)) {
                playUiSound(0);
            }
        }, AWTEvent.MOUSE_WHEEL_EVENT_MASK | AWTEvent.MOUSE_EVENT_MASK);
    }

    private void animateNebulaDock(JPanel dock, Component launcher){
        final int fullHeight=82;
        final boolean opening=!dock.isVisible() || dock.getPreferredSize().height<fullHeight;
        if(dockAnimation!=null && dockAnimation.isRunning())dockAnimation.stop();
        if(opening){dock.setVisible(true);dockGlowProgress=0f;dock.setPreferredSize(new Dimension(10,0));}
        final int startHeight=dock.getPreferredSize().height;
        final int targetHeight=opening?fullHeight:0;
        final long started=System.currentTimeMillis();
        dockAnimation=new javax.swing.Timer(16,null);
        dockAnimation.addActionListener(event->{
            float t=Math.min(1f,(System.currentTimeMillis()-started)/320f);
            float eased=1f-(float)Math.pow(1f-t,3);
            int height=Math.round(startHeight+(targetHeight-startHeight)*eased);
            dockGlowProgress=opening?eased:1f-eased;
            dock.setPreferredSize(new Dimension(10,Math.max(0,height)));
            dock.revalidate();
            Container parent=dock.getParent();
            if(parent!=null){parent.revalidate();parent.repaint();}
            frame.revalidate();frame.repaint();
            if(t>=1f){
                dockAnimation.stop();dockGlowProgress=opening?1f:0f;
                dock.setPreferredSize(new Dimension(10,opening?fullHeight:0));
                if(!opening)dock.setVisible(false);
                dock.revalidate();
                if(parent!=null){parent.revalidate();parent.repaint();}
                frame.revalidate();frame.repaint();
            }
        });
        dockAnimation.start();
    }

    private JButton dockSideButton(String glyph,String tooltip){
        JButton b=dockIconButton(glyph,tooltip);
        b.setPreferredSize(new Dimension(64,72));
        return b;
    }

    private JButton dockIconButton(String glyph,String tooltip){
        JButton b=new JButton(glyph){
            @Override protected void paintComponent(Graphics graphics){
                Graphics2D g=(Graphics2D)graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                int w=getWidth(),h=getHeight();
                Color glow=getModel().isRollover()?new Color(210,100,255):new Color(75,180,255);
                g.setColor(new Color(4,9,25,245));g.fillRoundRect(3,3,w-6,h-6,18,18);
                g.setStroke(new BasicStroke(2f));g.setColor(new Color(glow.getRed(),glow.getGreen(),glow.getBlue(),190));
                g.drawRoundRect(3,3,w-6,h-6,18,18);
                g.setColor(new Color(255,255,255,35));g.drawRoundRect(7,7,w-14,h-14,14,14);
                String key=tooltip.toLowerCase(Locale.ROOT);
                String assetKey=key.contains("fichier")?"folder":key.contains("application")?"appmanager":
                        key.contains("document")?"document":key.contains("télécharg")?"download":
                        key.contains("image")?"photo":key.contains("musique")?"music":
                        key.contains("vidéo")?"video":key.contains("manette")?"android":
                        key.contains("terminal")?"terminal":"";
                Path asset=assetKey.isEmpty()?null:findBundledImage(assetKey);
                if(getIcon()!=null) {
                    getIcon().paintIcon(this,g,(w-48)/2,(h-48)/2);
                } else if(asset!=null) {
                    Image image=new ImageIcon(asset.toString()).getImage();
                    g.drawImage(image,(w-44)/2,(h-44)/2,44,44,this);
                } else {
                    g.setFont(new Font("SansSerif",Font.BOLD,29));FontMetrics fm=g.getFontMetrics();
                    g.setColor(Color.WHITE);g.drawString(glyph,(w-fm.stringWidth(glyph))/2,(h+fm.getAscent()-fm.getDescent())/2);
                }
                g.dispose();
            }
        };
        b.setToolTipText(tooltip);b.setPreferredSize(new Dimension(62,68));
        b.setContentAreaFilled(false);b.setBorderPainted(false);b.setFocusPainted(false);
        b.setOpaque(false);b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private void showPowerMenu(Component anchor){
        JPopupMenu menu=new JPopupMenu();
        for(String option:List.of("Veille","Redémarrer","Éteindre")){
            JMenuItem item=new JMenuItem(option);
            item.addActionListener(e->{
                if(JOptionPane.showConfirmDialog(frame,option+" le système GeniOS ?","Alimentation",
                        JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;
                String command=option.equals("Veille")?"systemctl suspend":
                        option.equals("Redémarrer")?"systemctl reboot":"systemctl poweroff";
                try{new ProcessBuilder("/bin/sh","-c",command).start();}
                catch(IOException ex){error(ex);}
            });
            menu.add(item);
        }
        menu.show(anchor,0,anchor.getHeight());
    }

    /** A distinctive raised half-dome launcher, not a Windows-style square button. */
    private static final class LauncherButton extends JButton {
        LauncherButton() {
            setPreferredSize(new Dimension(68, 54));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            Path launcherPng = Paths.get("/usr/share/genios/icons/demi_cercle.png");
            if (Files.isRegularFile(launcherPng)) {
                try {
                    BufferedImage image=javax.imageio.ImageIO.read(launcherPng.toFile());
                    if(image!=null && w>0 && h>0) {
                        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                        g.drawImage(image,0,0,w,h,this);
                        g.dispose();
                        return;
                    }
                } catch(IOException ignored) { }
            }
            java.awt.geom.Path2D dome = new java.awt.geom.Path2D.Float();
            dome.moveTo(2, h - 1);
            dome.curveTo(2, h * .30, w * .20, 1, w * .50, 1);
            dome.curveTo(w * .80, 1, w - 2, h * .30, w - 2, h - 1);
            dome.closePath();
            Color top = getModel().isPressed() ? new Color(95, 20, 150) :
                    getModel().isRollover() ? new Color(220, 70, 255) : new Color(125, 35, 205);
            g.setPaint(new GradientPaint(0, 2, top, 0, h, new Color(20, 18, 58)));
            g.fill(dome);
            g.setColor(new Color(255, 125, 255, 210));
            g.setStroke(new BasicStroke(1.4f));
            g.draw(dome);
            g.setColor(new Color(255, 255, 255, 70));
            g.drawArc(12, 7, w - 24, h - 20, 12, 156);
            g.setFont(new Font("SansSerif", Font.BOLD, 25));
            FontMetrics fm = g.getFontMetrics();
            String mark = "✦";
            g.setColor(Color.WHITE);
            g.drawString(mark, (w - fm.stringWidth(mark)) / 2, h - 13);
            g.dispose();
        }
    }

    private void updateClock() {
        if (clockLabel != null) {
            clockLabel.setText(LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm    EEE d MMM", Locale.FRENCH)));
        }
    }

    private static String readBatteryStatus() {
        Path power = Paths.get("/sys/class/power_supply");
        if (!Files.isDirectory(power)) return "▰";
        try (java.util.stream.Stream<Path> devices = Files.list(power)) {
            Optional<Path> battery = devices.filter(p -> p.getFileName().toString().startsWith("BAT"))
                    .findFirst();
            if (battery.isPresent()) {
                Path capacity = battery.get().resolve("capacity");
                if (Files.isReadable(capacity)) return Files.readString(capacity).trim() + "%";
            }
        } catch (Exception ignored) { }
        return "▰";
    }

    private JButton button(String label) {
        JButton b = new JButton(label);
        b.setForeground(TEXT); b.setBackground(PANEL2); b.setFocusPainted(false);
        b.setBorder(new CompoundBorder(new LineBorder(new Color(56,189,248,90)), new EmptyBorder(6,10,6,10)));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private Path findBundledWallpaper() {
        Path root=Paths.get("/usr/share/genios/wallpapers");
        if(!Files.isDirectory(root)) return null;
        try(java.util.stream.Stream<Path> files=Files.list(root)) {
            return files.filter(Files::isRegularFile)
                    .filter(p->p.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(png|jpg|jpeg|webp|bmp|gif)$"))
                    .sorted(Comparator.comparing(p->p.getFileName().toString()))
                    .findFirst().orElse(null);
        } catch(IOException ignored) { return null; }
    }

    private Path findBundledImage(String keyword) {
        String key=keyword.toLowerCase(Locale.ROOT);
        if(bundledImageCache.containsKey(key)) return bundledImageCache.get(key);
        if(bundledImageMisses.contains(key)) return null;
        Path root=Paths.get("/usr/share/genios/icons");
        if(!Files.isDirectory(root)) { bundledImageMisses.add(key); return null; }
        try(java.util.stream.Stream<Path> files=Files.walk(root,6)) {
            Path found=files.filter(Files::isRegularFile)
                    .filter(p->p.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(png|jpg|jpeg|webp)$"))
                    .filter(p->p.getFileName().toString().toLowerCase(Locale.ROOT).contains(key))
                    .findFirst().orElse(null);
            if(found==null) bundledImageMisses.add(key); else bundledImageCache.put(key,found);
            return found;
        } catch(IOException ignored) { bundledImageMisses.add(key); return null; }
    }

    /** Resolve the supplied PNG artwork for folders and common file types. */
    private ImageIcon loadFileIcon(Path file,int size) {
        boolean directory=Files.isDirectory(file);
        String name=file.getFileName()==null?file.toString():file.getFileName().toString();
        String lower=name.toLowerCase(Locale.ROOT);
        String extension="";
        int dot=lower.lastIndexOf('.');
        if(dot>=0&&dot<lower.length()-1)extension=lower.substring(dot+1);
        String asset;
        if(directory) asset="folder";
        else if(extension.equals("mdc")) asset="mdc";
        else if(extension.equals("apk")) asset="apk";
        else if(Set.of("png","jpg","jpeg","gif","bmp","webp","svg").contains(extension)) asset="photo";
        else if(Set.of("mp3","wav","wave","flac","ogg","oga","opus","m4a","aac","aiff","aif","mid","midi").contains(extension)) asset="music";
        else if(Set.of("mp4","m4v","mkv","webm","avi","mov","qt","wmv","flv","mpeg","mpg","mpe","3gp","3g2","ts","m2ts","mts","vob","ogv","y4m").contains(extension)) asset="video";
        else if(Set.of("zip","7z","rar","tar","gz","bz2","xz").contains(extension)) asset="download";
        else if(Set.of("deb","rpm","appimage","exe").contains(extension)) asset="installer";
        else asset="document";
        String cacheKey=asset+":"+size+(asset.equals("mdc")?":"+file.toAbsolutePath():"");
        ImageIcon cached=fileIconCache.get(cacheKey);
        if(cached!=null)return cached;
        ImageIcon result=null;
        if(asset.equals("mdc")) result=loadMdcPackageIcon(file,size);
        if(result==null) {
            Path image=Paths.get("/usr/share/genios/icons").resolve(asset+".png");
            if(!Files.isRegularFile(image))image=findBundledImage(asset);
            if(image!=null) {
                Image loaded=new ImageIcon(image.toString()).getImage();
                result=new ImageIcon(loaded.getScaledInstance(size,size,Image.SCALE_SMOOTH));
            }
        }
        if(result==null) {
            try {
                Icon system=FileSystemView.getFileSystemView().getSystemIcon(file.toFile());
                if(system instanceof ImageIcon imageIcon) {
                    Image loaded=imageIcon.getImage();
                    result=new ImageIcon(loaded.getScaledInstance(size,size,Image.SCALE_SMOOTH));
                }
            } catch(Exception ignored) { }
        }
        if(result!=null)fileIconCache.put(cacheKey,result);
        return result;
    }

    private ImageIcon loadDockEntryIcon(String appName,String fallbackKey) {
        if ("mdc".equals(fallbackKey)) {
            ImageIcon packaged=loadMdcPackageIcon(APPS.resolve(appName+".MDC"),48);
            if(packaged!=null)return packaged;
            Path generic=Paths.get("/usr/share/genios/icons/mdc.png");
            if(Files.isRegularFile(generic))return new ImageIcon(new ImageIcon(generic.toString()).getImage()
                    .getScaledInstance(48,48,Image.SCALE_SMOOTH));
        }
        Path asset=Paths.get("/usr/share/genios/icons").resolve(fallbackKey+".png");
        if(!Files.isRegularFile(asset)) asset=findBundledImage(fallbackKey);
        if(asset==null)return null;
        Image image=new ImageIcon(asset.toString()).getImage();
        return new ImageIcon(image.getScaledInstance(48,48,Image.SCALE_SMOOTH));
    }

    private ImageIcon loadMdcPackageIcon(Path packagePath,int size) {
        if(!Files.isRegularFile(packagePath))return null;
        try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(packagePath.toFile())) {
            String iconPath=null;
            java.util.zip.ZipEntry txt=zip.getEntry("manifest.txt");
            if(txt!=null) {
                String manifest=new String(zip.getInputStream(txt).readAllBytes(),StandardCharsets.UTF_8);
                for(String line:manifest.split("\\R")) {
                    int equals=line.indexOf('=');
                    if(equals>0) {
                        String key=line.substring(0,equals).trim().toUpperCase(Locale.ROOT);
                        if(key.equals("ICON")||key.equals("ICON_PATH"))iconPath=line.substring(equals+1).trim();
                    }
                }
            }
            List<String> candidates=new ArrayList<>();
            if(iconPath!=null&&!iconPath.isBlank())candidates.add(iconPath);
            candidates.addAll(List.of("icon.png","icon.jpg","icon.jpeg","icon.webp","assets/icon.png","resources/icon.png"));
            for(String candidate:candidates) {
                java.util.zip.ZipEntry entry=zip.getEntry(candidate);
                if(entry==null||entry.isDirectory())continue;
                try(InputStream in=zip.getInputStream(entry)) {
                    Image image=javax.imageio.ImageIO.read(in);
                    if(image!=null)return new ImageIcon(image.getScaledInstance(size,size,Image.SCALE_SMOOTH));
                }
            }
        } catch(Exception ex) {
            System.err.println("[MDC_ICON] "+packagePath.getFileName()+": "+ex.getMessage());
        }
        return null;
    }

    private void hideDockForLaunch() {
        if(activeDock!=null && activeDock.isVisible()) {
            if(dockAnimation!=null && dockAnimation.isRunning()) dockAnimation.stop();
            activeDock.setPreferredSize(new Dimension(10,0));
            activeDock.setVisible(false);
            dockGlowProgress=0f;
            activeDock.revalidate();
            activeDock.repaint();
            frame.revalidate();
        }
    }

    private boolean isLiveSession() {
        if ("1".equals(System.getenv("GENIOS_LIVE")) ||
                "true".equalsIgnoreCase(System.getenv("GENIOS_LIVE"))) return true;
        return List.of("/run/live", "/run/casper", "/run/initramfs/live",
                "/lib/live/mount/medium").stream().map(Paths::get).anyMatch(Files::exists);
    }

    private void launchSystemInstaller() {
        List<List<String>> candidates = List.of(
                List.of("genios-installer"),
                List.of("calamares"));
        for (List<String> command : candidates) {
            try {
                new ProcessBuilder(command).start();
                System.out.println("[GENIOS_INSTALLER] Lanceur démarré : " + command.get(0));
                return;
            } catch (IOException ignored) {
                // Try the next installed graphical installer.
            }
        }
        JOptionPane.showMessageDialog(frame,
                "L’installateur graphique n’est pas encore présent dans cette image Live.\\n"
                + "Aucun disque n’a été modifié. L’installation complète sera disponible "
                + "lorsque le composant genios-installer sera intégré à l’ISO.",
                "Installateur GeniOS indisponible", JOptionPane.INFORMATION_MESSAGE);
    }

    private void addDesktopIcon(String icon, String name, Runnable action) {
        JButton b = new JButton() {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int x = (getWidth() - 58) / 2, y = 3;
                Color accent = "⚙".equals(icon) ? new Color(180, 135, 255) :
                        "▦".equals(icon) ? new Color(65, 205, 255) :
                        "⬇".equals(icon) ? new Color(80, 220, 180) : new Color(255, 190, 90);
                String assetKey=name.equals("Installer GeniOS")?"installer":name.equals("Mes fichiers")?"folder":name.equals("Paramètres")?"settings":
                        name.equals("Corbeille")?"garbage":name.equals("Galerie")?"photo":
                        name.equals("Applications")?"appmanager":name.equals("Jeux")?"computer":
                        name.toLowerCase(Locale.ROOT).replace(" ","");
                Path asset=findBundledImage(assetKey);
                if(asset!=null) {
                    Image image=new ImageIcon(asset.toString()).getImage();
                    g.drawImage(image,(getWidth()-58)/2,2,58,58,this);
                } else {
                    g.setPaint(new GradientPaint(x, y, new Color(38, 55, 92), x + 58, y + 58, new Color(12, 20, 43)));
                    g.fillRoundRect(x, y, 58, 58, 18, 18);
                    g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 170));
                    g.setStroke(new BasicStroke(1.7f)); g.drawRoundRect(x, y, 58, 58, 18, 18);
                    g.setColor(accent); g.setFont(new Font("SansSerif", Font.BOLD, 27));
                    FontMetrics fm = g.getFontMetrics();
                    g.drawString(icon, (getWidth() - fm.stringWidth(icon)) / 2, 41);
                }
                g.setFont(new Font("SansSerif", Font.PLAIN, 11));
                FontMetrics fm = g.getFontMetrics(); g.setColor(new Color(240, 246, 255));
                g.drawString(name, (getWidth() - fm.stringWidth(name)) / 2, 78);
                g.dispose();
            }
        };
        b.setToolTipText(name);
        b.setBounds(18, 18 + desktop.getComponentCount() * 94, 94, 84);
        b.setOpaque(false); b.setContentAreaFilled(false); b.setBorderPainted(false);
        b.setFocusPainted(false); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.addActionListener(e -> action.run());
        desktop.add(b, JLayeredPane.DEFAULT_LAYER);
    }

    private ImageIcon loadApplicationIcon(String appName,int size) {
        Path root=Paths.get("/usr/share/genios/icons");
        if(!Files.isDirectory(root))return null;
        String key=appName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","");
        try(java.util.stream.Stream<Path> files=Files.walk(root,4)){
            Optional<Path> match=files.filter(Files::isRegularFile)
                    .filter(p->p.getFileName().toString().matches("(?i).+\\.(png|jpg|jpeg|webp|gif|svg)$"))
                    .filter(p->{String n=p.getFileName().toString().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","");return n.startsWith(key)||key.startsWith(n.replaceAll("\\.(png|jpg|jpeg|webp|gif|svg)$",""));})
                    .findFirst();
            if(match.isPresent()&&!match.get().toString().toLowerCase(Locale.ROOT).endsWith(".svg")){
                Image image=javax.imageio.ImageIO.read(match.get().toFile());
                if(image!=null)return new ImageIcon(image.getScaledInstance(size,size,Image.SCALE_SMOOTH));
            }
        }catch(Exception ex){System.err.println("[GENIOS_ICONS] "+ex.getMessage());}
        return null;
    }

    private void showLauncher() {
        JPopupMenu menu = new JPopupMenu();
        menu.setBorder(new CompoundBorder(new LineBorder(new Color(215, 75, 255, 190), 1, true),
                new EmptyBorder(0, 0, 0, 0)));
        menu.setBackground(new Color(8, 8, 24));
        menu.setFocusable(true);

        JPanel shell = new JPanel(new BorderLayout(0, 12));
        shell.setPreferredSize(new Dimension(430, 390));
        shell.setBackground(new Color(8, 8, 24, 250));
        shell.setBorder(new EmptyBorder(18, 18, 16, 18));

        JPanel heading = new JPanel(new BorderLayout(0, 3));
        heading.setOpaque(false);
        JLabel brand = new JLabel("GENI·OS  /  NEBULA");
        brand.setForeground(new Color(244, 145, 255));
        brand.setFont(new Font("SansSerif", Font.BOLD, 17));
        JLabel hint = new JLabel("Votre espace d’applications");
        hint.setForeground(new Color(160, 174, 205));
        hint.setFont(new Font("SansSerif", Font.PLAIN, 11));
        heading.add(brand, BorderLayout.NORTH);
        heading.add(hint, BorderLayout.SOUTH);

        JTextField search = new JTextField();
        search.setToolTipText("Rechercher une application");
        search.setBackground(new Color(19, 23, 48));
        search.setForeground(TEXT);
        search.setCaretColor(new Color(230, 120, 255));
        search.setFont(new Font("SansSerif", Font.PLAIN, 13));
        search.setBorder(new CompoundBorder(new LineBorder(new Color(125, 70, 190, 170), 1, true),
                new EmptyBorder(9, 11, 9, 11)));

        JPanel top = new JPanel(new BorderLayout(0, 12));
        top.setOpaque(false);
        top.add(heading, BorderLayout.NORTH);
        top.add(search, BorderLayout.SOUTH);

        JPanel grid = new JPanel(new GridLayout(0, 3, 9, 9));
        grid.setOpaque(false);
        JPanel gridWrap = new JPanel(new BorderLayout());
        gridWrap.setOpaque(false);
        gridWrap.add(grid, BorderLayout.NORTH);

        Object[][] apps = {
                {"📁", "Explorateur", (Runnable) () -> openExplorer(HOME)},
                {"▦", "Applications MDC", (Runnable) this::openMdcManager},
                {"⚙", "Paramètres", (Runnable) this::openSettings},
                {"▤", "Documents", (Runnable) () -> openExplorer(HOME.resolve("Documents"))},
                {"⬇", "Téléchargements", (Runnable) () -> openExplorer(HOME.resolve("Downloads"))},
                {"⌘", "Terminal", (Runnable) this::openTerminal},
                {"🎮", "Manettes", (Runnable) this::openGamepadSettings},
                {"⌨", "Raccourcis clavier", (Runnable) this::showKeyboardShortcuts},
                {"✦", "À propos", (Runnable) this::about}
        };

        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            grid.removeAll();
            String query = search.getText().trim().toLowerCase(Locale.ROOT);
            for (Object[] app : apps) {
                String name = (String) app[1];
                if (!query.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(query)) continue;
                ImageIcon appIcon=loadApplicationIcon(name,48);
                JButton tile = new JButton("<html><div style='font-size:11px;color:#f1edff'>"
                        + name + "</div></html>",appIcon);
                if(appIcon==null)tile.setText("<html><div style='font-size:25px;color:#ed8cff'>"
                        + app[0] + "</div><div style='font-size:11px;color:#f1edff'>"
                        + name + "</div></html>");
                tile.setHorizontalTextPosition(SwingConstants.CENTER);
                tile.setVerticalTextPosition(SwingConstants.CENTER);
                tile.setVerticalAlignment(SwingConstants.CENTER);
                tile.setBackground(new Color(22, 24, 54, 235));
                tile.setForeground(TEXT);
                tile.setFocusPainted(false);
                tile.setOpaque(true);
                tile.setBorder(new CompoundBorder(new LineBorder(new Color(111, 75, 180, 145), 1, true),
                        new EmptyBorder(12, 4, 12, 4)));
                tile.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                Runnable action = (Runnable) app[2];
                tile.addActionListener(e -> { menu.setVisible(false); action.run(); });
                installAppDragSource(tile, name);
                grid.add(tile);
            }
            if (grid.getComponentCount() == 0) {
                JLabel empty = new JLabel("Aucune application trouvée", SwingConstants.CENTER);
                empty.setForeground(new Color(160, 174, 205));
                grid.add(empty);
            }
            grid.revalidate();
            grid.repaint();
        };
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { rebuild[0].run(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { rebuild[0].run(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { rebuild[0].run(); }
        });
        rebuild[0].run();

        shell.add(top, BorderLayout.NORTH);
        shell.add(new JScrollPane(gridWrap), BorderLayout.CENTER);
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        footer.setOpaque(false);
        JButton backToDesktop = button("← Retour au bureau");
        backToDesktop.addActionListener(e -> { menu.setVisible(false); showDesktop(); });
        JButton quickSettings = button("⚙ Paramètres");
        quickSettings.addActionListener(e -> { menu.setVisible(false); openSettings(); });
        footer.add(backToDesktop);
        footer.add(quickSettings);
        shell.add(footer, BorderLayout.SOUTH);
        menu.add(shell);
        menu.setPopupSize(430, 390);
        int x = Math.max(8, (frame.getWidth() - 430) / 2);
        int y = Math.max(8, frame.getHeight() - 390 - 58);
        menu.show(frame, x, y);
        SwingUtilities.invokeLater(search::requestFocusInWindow);
    }

    private JInternalFrame createWindow(String id, String title, int width, int height) {
        hideDockForLaunch();
        // Every launch creates a separate window, even for the same application.
        // The logical id is kept only as a prefix for diagnostics/task tracking.
        final String windowKey = id + "#" + (++windowSequence);
        JInternalFrame w = new JInternalFrame(title, true, true, true, true);
        playUiSound(1);
        w.setSize(width,height);
        int offset = (int)((windowSequence * 28) % 180);
        w.setLocation(95+offset,55+offset);
        w.getContentPane().setBackground(BG);
        w.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        w.addInternalFrameListener(new InternalFrameAdapter() {
            @Override public void internalFrameClosed(InternalFrameEvent e) {
                windows.remove(windowKey);
                rebuildTaskApps();
            }
        });
        windows.put(windowKey,w);
        desktop.add(w, JLayeredPane.PALETTE_LAYER);
        w.setVisible(true);
        try { w.setSelected(true); } catch (Exception ignored) {}
        rebuildTaskApps();
        return w;
    }

    /**
     * Global Nebula keyboard shortcuts. Bindings live on the desktop root pane,
     * so they work while an application window is focused without stealing
     * normal typing shortcuts from text fields.
     */
    private void installKeyboardShortcuts() {
        JRootPane root = frame.getRootPane();
        InputMap input = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap actions = root.getActionMap();

        bindShortcut(input, actions, "meta E", "genios-explorer", () -> openExplorer(HOME));
        bindShortcut(input, actions, "meta D", "genios-show-desktop", this::showDesktop);
        bindShortcut(input, actions, "meta I", "genios-settings", this::openSettings);
        bindShortcut(input, actions, "meta R", "genios-run", this::openTerminal);
        bindShortcut(input, actions, "ctrl alt T", "genios-terminal", this::openTerminal);
        bindShortcut(input, actions, "ctrl shift ESCAPE", "genios-task-manager", this::openTaskManager);
        bindShortcut(input, actions, "ctrl W", "genios-close-window", this::closeActiveWindowOrShowLauncher);
        bindShortcut(input, actions, "ctrl F4", "genios-close-window-f4", this::closeActiveWindowOrShowLauncher);
        bindShortcut(input, actions, "meta TAB", "genios-next-window", this::activateNextWindow);
        bindShortcut(input, actions, "alt TAB", "genios-alt-tab", this::activateNextWindow);
        bindShortcut(input, actions, "meta SPACE", "genios-launcher", this::showLauncher);
        bindShortcut(input, actions, "F1", "genios-keyboard-help", this::showKeyboardShortcuts);
        bindShortcut(input, actions, "meta M", "genios-minimize-window", this::minimizeActiveWindow);
        bindShortcut(input, actions, "meta LEFT", "genios-snap-left", () -> snapActiveWindow(false));
        bindShortcut(input, actions, "meta RIGHT", "genios-snap-right", () -> snapActiveWindow(true));
        bindShortcut(input, actions, "meta UP", "genios-maximize-window", this::maximizeActiveWindow);
        bindShortcut(input, actions, "meta DOWN", "genios-restore-window", this::restoreActiveWindow);
    }

    private void bindShortcut(InputMap input, ActionMap actions, String stroke,
                              String name, Runnable operation) {
        KeyStroke key = KeyStroke.getKeyStroke(stroke);
        if (key == null) {
            System.err.println("[GENIOS_SHORTCUTS] Raccourci ignoré (invalide) : " + stroke);
            return;
        }
        input.put(key, name);
        actions.put(name, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                operation.run();
            }
        });
    }

    private void showKeyboardShortcuts() {
        String help = """
                RACCOURCIS GÉNÉRAUX
                Super + E          Explorateur de fichiers
                Super + D          Afficher le bureau
                Super + I          Paramètres
                Super + R          Terminal / Exécuter
                Ctrl + Alt + T     Terminal
                Ctrl + Shift + Échap  Gestionnaire des tâches
                Super + Espace     Lanceur d’applications
                Alt + Tab          Fenêtre suivante
                Super + Tab        Fenêtre suivante
                Alt + F4           Fermer la fenêtre active
                Ctrl + W           Fermer la fenêtre active
                F1                 Aide et raccourcis clavier

                GESTION DES FENÊTRES
                Super + ← / →      Ancrer à gauche / droite
                Super + ↑          Agrandir la fenêtre
                Super + ↓          Restaurer la fenêtre
                Super + M          Réduire la fenêtre

                EXPLORATEUR
                Ctrl + N           Nouvelle fenêtre d’explorateur
                Ctrl + Shift + N   Nouveau dossier
                Ctrl + Alt + N     Nouveau fichier
                Ctrl + A           Tout sélectionner
                Ctrl + C / X / V   Copier / Couper / Coller
                F2                 Renommer
                Suppr              Mettre à la corbeille / Supprimer
                F5                 Actualiser
                Ctrl + F           Rechercher
                Ctrl + L           Modifier l’emplacement
                Alt + ↑            Dossier parent
                Alt + ←            Dossier parent
                Entrée             Ouvrir l’élément sélectionné
                Échap              Effacer la recherche / quitter la sélection

                Les raccourcis Super utilisent la touche Windows du clavier.
                """;
        JTextArea text = new JTextArea(help);
        text.setEditable(false);
        text.setFocusable(true);
        text.setBackground(PANEL);
        text.setForeground(TEXT);
        text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        text.setBorder(new EmptyBorder(12, 14, 12, 14));
        JOptionPane.showMessageDialog(frame, new JScrollPane(text),
                "Aide — Raccourcis clavier GeniOS", JOptionPane.INFORMATION_MESSAGE);
    }

    private void minimizeActiveWindow() {
        JInternalFrame active = desktop.getSelectedFrame();
        if (active == null) return;
        try { active.setIcon(true); } catch (java.beans.PropertyVetoException ignored) { }
    }

    private void restoreActiveWindow() {
        JInternalFrame active = desktop.getSelectedFrame();
        if (active == null) return;
        try {
            if (active.isIcon()) active.setIcon(false);
            if (active.isMaximum()) active.setMaximum(false);
            active.setSelected(true);
            active.toFront();
        } catch (java.beans.PropertyVetoException ignored) { }
    }

    private void maximizeActiveWindow() {
        JInternalFrame active = desktop.getSelectedFrame();
        if (active == null) return;
        try {
            if (active.isIcon()) active.setIcon(false);
            active.setMaximum(true);
            active.setSelected(true);
        } catch (java.beans.PropertyVetoException ignored) { }
    }

    private void snapActiveWindow(boolean right) {
        JInternalFrame active = desktop.getSelectedFrame();
        if (active == null) return;
        if (active.isIcon()) {
            try { active.setIcon(false); } catch (java.beans.PropertyVetoException ignored) { }
        }
        int width = Math.max(320, desktop.getWidth() / 2);
        int height = Math.max(240, desktop.getHeight());
        try { active.setMaximum(false); } catch (java.beans.PropertyVetoException ignored) { }
        active.setBounds(right ? desktop.getWidth() - width : 0, 0, width, height);
        try { active.setSelected(true); } catch (java.beans.PropertyVetoException ignored) { }
    }

    private void activateNextWindow() {
        List<JInternalFrame> open = new ArrayList<>();
        for (JInternalFrame window : windows.values()) {
            if (window.isDisplayable() && window.isVisible() && !window.isIcon()) open.add(window);
        }
        if (open.isEmpty()) {
            desktop.requestFocusInWindow();
            return;
        }
        JInternalFrame current = desktop.getSelectedFrame();
        int index = current == null ? -1 : open.indexOf(current);
        JInternalFrame next = open.get((index + 1) % open.size());
        try {
            next.setIcon(false);
            next.setSelected(true);
            next.toFront();
        } catch (java.beans.PropertyVetoException ignored) {
            next.setVisible(true);
        }
    }

    private void openTaskManager() {
        JInternalFrame w = createWindow("task-manager", "Gestionnaire des tâches", 620, 430);
        JPanel panel = appPanel();
        DefaultListModel<String> model = new DefaultListModel<>();
        model.addElement("Mémoire JVM : " + formatSize(Runtime.getRuntime().totalMemory()
                - Runtime.getRuntime().freeMemory()) + " utilisée");
        model.addElement("Mémoire maximale JVM : " + formatSize(Runtime.getRuntime().maxMemory()));
        model.addElement("Processeurs : " + Runtime.getRuntime().availableProcessors());
        model.addElement("Fenêtres ouvertes : " + windows.size());
        model.addElement("Système : " + System.getProperty("os.name") + " / " + System.getProperty("os.arch"));
        JList<String> list = new JList<>(model);
        list.setBackground(PANEL);
        list.setForeground(TEXT);
        panel.add(new JLabel("État des ressources GeniOS"), BorderLayout.NORTH);
        panel.add(new JScrollPane(list), BorderLayout.CENTER);
        JButton refresh = button("Actualiser");
        refresh.addActionListener(e -> {
            model.clear();
            model.addElement("Mémoire JVM : " + formatSize(Runtime.getRuntime().totalMemory()
                    - Runtime.getRuntime().freeMemory()) + " utilisée");
            model.addElement("Mémoire maximale JVM : " + formatSize(Runtime.getRuntime().maxMemory()));
            model.addElement("Processeurs : " + Runtime.getRuntime().availableProcessors());
            model.addElement("Fenêtres ouvertes : " + windows.size());
            model.addElement("Système : " + System.getProperty("os.name") + " / " + System.getProperty("os.arch"));
        });
        panel.add(refresh, BorderLayout.SOUTH);
        w.setContentPane(panel);
    }

    private void closeActiveWindowOrShowLauncher() {
        // Alt+F4 closes only an actual application window. It must never open
        // the half-circle launcher: that launcher is reserved for its own click.
        JInternalFrame active = desktop.getSelectedFrame();
        if (active != null && active.isDisplayable()) {
            active.dispose();
        } else {
            desktop.requestFocusInWindow();
        }
    }

    private void showDesktop() {
        for (JInternalFrame window : new ArrayList<>(windows.values())) {
            if (!window.isDisplayable()) continue;
            try { window.setIcon(true); } catch (Exception ignored) { window.setVisible(false); }
        }
        desktop.requestFocusInWindow();
    }

    private void installAppDragSource(JComponent source, String appName) {
        source.setTransferHandler(new TransferHandler() {
            @Override protected Transferable createTransferable(JComponent component) {
                return new StringSelection("GENIOS_APP:" + appName);
            }
            @Override public int getSourceActions(JComponent component) { return COPY; }
        });
        source.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) {
                source.putClientProperty("genios.drag.origin", event.getPoint());
            }
            @Override public void mouseReleased(MouseEvent event) {
                source.putClientProperty("genios.drag.origin", null);
            }
        });
        source.addMouseMotionListener(new MouseMotionAdapter() {
            @Override public void mouseDragged(MouseEvent event) {
                Point origin = (Point)source.getClientProperty("genios.drag.origin");
                if (origin == null || (event.getModifiersEx() & InputEvent.BUTTON1_DOWN_MASK) == 0) return;
                if (Math.abs(event.getX() - origin.x) + Math.abs(event.getY() - origin.y) >= 8) {
                    source.putClientProperty("genios.drag.origin", null);
                    source.getTransferHandler().exportAsDrag(source, event, TransferHandler.COPY);
                }
            }
        });
    }

    private void installDesktopDropTarget() {
        desktop.setTransferHandler(new TransferHandler() {
            @Override public boolean canImport(TransferSupport support) {
                return support.isDataFlavorSupported(DataFlavor.stringFlavor)
                        || support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
            }
            @Override public boolean importData(TransferSupport support) {
                if (!canImport(support)) return false;
                try {
                    if (support.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                        String value = (String)support.getTransferable().getTransferData(DataFlavor.stringFlavor);
                        if (!value.startsWith("GENIOS_APP:")) return false;
                        String appName = value.substring("GENIOS_APP:".length());
                        Point point = support.isDrop() ? support.getDropLocation().getDropPoint()
                                : new Point(45, 45);
                        addDesktopAppShortcut(appName, point);
                        return true;
                    }
                    Files.createDirectories(HOME);
                    Path destination = HOME.toRealPath();
                    @SuppressWarnings("unchecked")
                    List<File> files = (List<File>)support.getTransferable()
                            .getTransferData(DataFlavor.javaFileListFlavor);
                    boolean move = support.isDrop() && support.getDropAction() == MOVE;
                    for (File file : files) {
                        Path source = file.toPath().toRealPath();
                        if (!safePath(source)) throw new IOException("Source non autorisée.");
                        Path target = destination.resolve(source.getFileName()).normalize();
                        if (!target.getParent().equals(destination) || Files.exists(target, LinkOption.NOFOLLOW_LINKS))
                            throw new IOException("Un élément existe déjà sur le bureau : " + target.getFileName());
                        if (move) Files.move(source, target); else copyTree(source, target);
                    }
                    return true;
                } catch (Exception error) {
                    error(error);
                    return false;
                }
            }
        });
    }

    private void addDesktopAppShortcut(String appName, Point point) {
        Runnable action = appAction(appName);
        if (action == null) return;
        JButton shortcut = new JButton("<html><div style='font-size:25px'>✦</div><div>"
                + appName + "</div></html>");
        shortcut.setForeground(TEXT);
        shortcut.setBackground(new Color(13, 23, 46, 225));
        shortcut.setOpaque(true);
        shortcut.setFocusPainted(false);
        shortcut.setBorder(new CompoundBorder(new LineBorder(new Color(90, 150, 220, 130), 1, true),
                new EmptyBorder(7, 8, 7, 8)));
        shortcut.setHorizontalTextPosition(SwingConstants.CENTER);
        shortcut.setVerticalTextPosition(SwingConstants.CENTER);
        shortcut.setBounds(Math.max(8, Math.min(point.x - 48, desktop.getWidth() - 112)),
                Math.max(8, Math.min(point.y - 35, desktop.getHeight() - 105)), 104, 82);
        shortcut.setToolTipText("Ouvrir " + appName);
        shortcut.addActionListener(e -> action.run());
        shortcut.setComponentPopupMenu(desktopShortcutMenu(shortcut, appName));
        desktop.add(shortcut, JLayeredPane.DEFAULT_LAYER);
        desktop.revalidate();
        desktop.repaint();
    }

    private JPopupMenu desktopShortcutMenu(JButton shortcut, String appName) {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem open = new JMenuItem("Ouvrir");
        open.addActionListener(e -> shortcut.doClick());
        JMenuItem remove = new JMenuItem("Supprimer du bureau");
        remove.addActionListener(e -> {
            if(JOptionPane.showConfirmDialog(frame,"Supprimer ce raccourci du bureau ?",
                    "Supprimer le raccourci",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION) {
                desktop.remove(shortcut);desktop.revalidate();desktop.repaint();
            }
        });
        JMenuItem about = new JMenuItem("À propos de GeniOS");
        about.addActionListener(e -> this.about());
        menu.add(open);
        menu.addSeparator();
        menu.add(about);
        menu.addSeparator();
        menu.add(remove);
        return menu;
    }

    private Runnable appAction(String name) {
        switch (name) {
            case "Fichiers": case "Explorateur": return () -> openExplorer(HOME);
            case "Applications MDC": return this::openMdcManager;
            case "Documents": return () -> openExplorer(HOME.resolve("Documents"));
            case "Téléchargements": return () -> openExplorer(HOME.resolve("Downloads"));
            case "Images": return () -> openExplorer(HOME.resolve("Pictures"));
            case "Musique": return () -> openExplorer(HOME.resolve("Music"));
            case "Vidéos": return () -> openExplorer(HOME.resolve("Videos"));
            case "Terminal": return this::openTerminal;
            case "Manettes": return this::openGamepadSettings;
            case "Paramètres": return this::openSettings;
            case "À propos": return this::about;
            case "Raccourcis clavier": return this::showKeyboardShortcuts;
            default: return null;
        }
    }

    private void createHomeEntry(boolean directory, Point screenPoint) {
        String prompt = directory ? "Nom du nouveau dossier :" : "Nom du nouveau fichier (ex. notes.txt) :";
        String name = JOptionPane.showInputDialog(frame, prompt);
        if (name == null || name.isBlank()) return;
        try {
            Path desktopFolder=HOME.resolve("Desktop");
            Files.createDirectories(desktopFolder);
            Path base = desktopFolder.toRealPath();
            Path target = base.resolve(name.trim()).normalize();
            if (!base.equals(target.getParent()) || name.contains("/") || name.indexOf((char)92) >= 0
                    || name.equals(".") || name.equals(".."))
                throw new IOException("Nom invalide.");
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Un élément portant ce nom existe déjà.");
            if (directory) Files.createDirectory(target); else Files.createFile(target);
            Point position=screenPoint==null?new Point(24,24):screenPoint;
            addDesktopFileIcon(target,position);
            desktop.revalidate(); desktop.repaint();
        } catch (Exception error) { error(error); }
    }

    private void loadDesktopEntries() {
        Path desktopFolder=HOME.resolve("Desktop");
        try {
            Files.createDirectories(desktopFolder);
            List<Path> items;
            try(java.util.stream.Stream<Path> stream=Files.list(desktopFolder)) {
                items=stream.sorted(Comparator.comparing(p->p.getFileName().toString().toLowerCase(Locale.ROOT)))
                        .collect(Collectors.toList());
            }
            int index=0;
            for(Path item:items) {
                int col=index%4,row=index/4;
                addDesktopFileIcon(item,new Point(20+col*112,18+row*102));
                index++;
            }
        } catch(IOException ex) {
            System.err.println("[DESKTOP_FILES] "+ex.getMessage());
        }
    }

    private void addDesktopFileIcon(Path file,Point position) {
        boolean directory=Files.isDirectory(file);
        String label=file.getFileName().toString();
        JButton tile=new JButton("<html><div style='text-align:center;width:88px'>"+label+"</div></html>");
        tile.putClientProperty("genios.desktop.fileIcon",Boolean.TRUE);
        tile.setIcon(loadFileIcon(file,desktopIconSize));
        tile.setHorizontalTextPosition(SwingConstants.CENTER);
        tile.setVerticalTextPosition(SwingConstants.BOTTOM);
        tile.setForeground(TEXT); tile.setBackground(new Color(9,17,34,210));
        tile.setOpaque(false); tile.setContentAreaFilled(false); tile.setBorderPainted(false);
        tile.setFocusPainted(false); tile.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        int tileW=Math.max(88,desktopIconSize+40), tileH=desktopIconSize+42;
        int maxX=desktop.getWidth()>tileW?desktop.getWidth()-tileW-4:Integer.MAX_VALUE;
        int maxY=desktop.getHeight()>tileH?desktop.getHeight()-tileH-4:Integer.MAX_VALUE;
        int x=Math.max(8,Math.min(position.x,maxX));
        int y=Math.max(8,Math.min(position.y,maxY));
        tile.setBounds(x,y,tileW,tileH);
        tile.setToolTipText(file.toString());
        tile.addActionListener(e->{if(Files.isDirectory(file))openExplorer(file);else openFile(file);});
        tile.addMouseListener(new MouseAdapter(){
            @Override public void mousePressed(MouseEvent e){if(SwingUtilities.isRightMouseButton(e)){
                JPopupMenu menu=new JPopupMenu();
                JMenuItem open=new JMenuItem("Ouvrir");open.addActionListener(a->tile.doClick());
                JMenuItem remove=new JMenuItem("Retirer du bureau");remove.addActionListener(a->{desktop.remove(tile);desktop.repaint();});
                menu.add(open);menu.add(remove);menu.show(tile,e.getX(),e.getY());
            }}
        });
        desktop.add(tile,JLayeredPane.DEFAULT_LAYER);
        desktop.setComponentZOrder(tile,0);
    }

    private void pasteIntoHome() {
        if (clipboardPaths.isEmpty()) return;
        try {
            Files.createDirectories(HOME);
            Path destination = HOME.toRealPath();
            for (Path original : new ArrayList<>(clipboardPaths)) {
                Path source = original.toRealPath();
                if (!safePath(source)) throw new IOException("Source non autorisée.");
                Path target = destination.resolve(source.getFileName()).normalize();
                if (!target.getParent().equals(destination) || Files.exists(target))
                    throw new IOException("Destination déjà utilisée : " + target.getFileName());
                if (clipboardCut) Files.move(source, target); else copyTree(source, target);
            }
            if (clipboardCut) clipboardPaths.clear();
            openExplorer(destination);
        } catch (Exception error) { error(error); }
    }


    private void refreshDesktopIcons(String sortKey) {
        Path desktopFolder=HOME.resolve("Desktop");
        try {
            Files.createDirectories(desktopFolder);
            for(Component component:desktop.getComponents()) {
                if(component instanceof JComponent jc
                        && Boolean.TRUE.equals(jc.getClientProperty("genios.desktop.fileIcon")))
                    desktop.remove(component);
            }
            List<Path> items;
            try(java.util.stream.Stream<Path> stream=Files.list(desktopFolder)) {
                Comparator<Path> comparator;
                switch(sortKey) {
                    case "size": comparator=Comparator.<Path>comparingLong(p->{try{return Files.isDirectory(p)?0L:Files.size(p);}catch(IOException ex){return 0L;}}); break;
                    case "type": comparator=Comparator.<Path,String>comparing(p->{
                        String n=p.getFileName().toString(); int dot=n.lastIndexOf('.');
                        return (Files.isDirectory(p)?"0":dot<0?"":n.substring(dot+1)).toLowerCase(Locale.ROOT);
                    }); break;
                    case "date": comparator=Comparator.<Path>comparingLong(p->{try{return Files.getLastModifiedTime(p).toMillis();}catch(IOException ex){return 0L;}}).reversed(); break;
                    default: comparator=Comparator.<Path,String>comparing(p->p.getFileName().toString().toLowerCase(Locale.ROOT));
                }
                items=stream.sorted(comparator.thenComparing(p->p.getFileName().toString().toLowerCase(Locale.ROOT)))
                        .collect(Collectors.toList());
            }
            int index=0;
            for(Path item:items) {
                int col=index%4,row=index/4;
                addDesktopFileIcon(item,new Point(20+col*112,18+row*(desktopIconSize+48)));
                index++;
            }
            desktop.revalidate(); desktop.repaint();
        } catch(IOException ex) { error(ex); }
    }

    private void styleContextMenu(JPopupMenu menu) {
        Color menuBackground=new Color(239,246,252);
        Color menuForeground=new Color(8,18,32);
        menu.setBackground(menuBackground);
        menu.setForeground(menuForeground);
        menu.setBorder(new CompoundBorder(new LineBorder(new Color(56,189,248,190),1,true),
                new EmptyBorder(4,4,4,4)));
        for(Component component:menu.getComponents()) {
            if(component instanceof JMenuItem item) {
                item.setOpaque(true);
                item.setBackground(menuBackground);
                item.setForeground(menuForeground);
                item.setFont(new Font("Dialog",Font.PLAIN,12));
                if(item instanceof JMenu submenu) {
                    for(Component child:submenu.getMenuComponents()) {
                        if(child instanceof JMenuItem nested) {
                            nested.setOpaque(true);
                            nested.setBackground(menuBackground);
                            nested.setForeground(menuForeground);
                        }
                    }
                }
            }
        }
    }

    private void installDesktopContextMenu() {
        desktop.addMouseListener(new MouseAdapter() {
            private void showContext(MouseEvent e) {
                if (!SwingUtilities.isRightMouseButton(e) || e.getID() != MouseEvent.MOUSE_RELEASED) return;
                JPopupMenu context = new JPopupMenu();
                JMenuItem explorer = new JMenuItem("Ouvrir l’explorateur");
                explorer.addActionListener(event -> openExplorer(HOME));
                JMenuItem settings = new JMenuItem("Paramètres");
                settings.addActionListener(event -> openSettings());
                JMenuItem wallpaper = new JMenuItem("Personnaliser le fond d’écran");
                wallpaper.addActionListener(event -> chooseWallpaper());
                JMenu display = new JMenu("Affichage");
                ButtonGroup iconSizes = new ButtonGroup();
                for (int size : new int[]{32,48,64}) {
                    JRadioButtonMenuItem item = new JRadioButtonMenuItem(
                            size==32?"Petites icônes":size==48?"Icônes moyennes":"Grandes icônes",
                            desktopIconSize==size);
                    iconSizes.add(item); display.add(item);
                    item.addActionListener(event -> { desktopIconSize=size; refreshDesktopIcons(desktopSort); });
                }
                JMenu sort = new JMenu("Trier par");
                for (String[] option : new String[][]{{"Nom","name"},{"Taille","size"},{"Type","type"},{"Date de modification","date"}}) {
                    JMenuItem item = new JMenuItem(option[0]);
                    item.addActionListener(event -> { desktopSort=option[1]; refreshDesktopIcons(desktopSort); });
                    sort.add(item);
                }
                JMenu create = new JMenu("Nouveau");
                JMenuItem newFolder = new JMenuItem("Dossier");
                newFolder.addActionListener(event -> createHomeEntry(true, e.getPoint()));
                JMenuItem newFile = new JMenuItem("Fichier texte");
                newFile.addActionListener(event -> createHomeEntry(false, e.getPoint()));
                create.add(newFolder); create.add(newFile);
                JMenuItem paste = new JMenuItem("Coller");
                paste.setEnabled(!clipboardPaths.isEmpty());
                paste.addActionListener(event -> pasteIntoHome());
                JMenuItem refresh = new JMenuItem("Actualiser");
                refresh.addActionListener(event -> refreshDesktopIcons(desktopSort));
                JMenuItem terminal = new JMenuItem("Ouvrir dans le Terminal");
                terminal.addActionListener(event -> openTerminal());
                JMenuItem displaySettings = new JMenuItem("Paramètres d’affichage");
                displaySettings.addActionListener(event -> openSettings());
                JMenuItem delete = new JMenuItem("Supprimer le raccourci sélectionné");
                delete.setEnabled(desktop.getSelectedFrame()!=null);
                delete.addActionListener(event -> {
                    JInternalFrame selected=desktop.getSelectedFrame();
                    if(selected!=null && JOptionPane.showConfirmDialog(frame,
                            "Fermer cette fenêtre ?","Confirmation",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION)
                        selected.dispose();
                });
                JMenuItem showDesk = new JMenuItem("Afficher le bureau");
                showDesk.addActionListener(event -> showDesktop());
                context.add(explorer);
                context.add(display); context.add(sort); context.add(refresh);
                context.add(create); context.add(paste); context.add(delete);
                context.addSeparator(); context.add(terminal); context.add(displaySettings);
                context.add(settings); context.add(wallpaper);
                JMenuItem keyboardHelp = new JMenuItem("Raccourcis clavier");
                keyboardHelp.addActionListener(event -> showKeyboardShortcuts());
                JMenuItem about = new JMenuItem("À propos de GeniOS");
                about.addActionListener(event -> about());
                context.addSeparator();
                context.add(keyboardHelp);
                context.add(about);
                context.addSeparator();
                context.add(showDesk);
                styleContextMenu(context);
                context.show(desktop, e.getX(), e.getY());
            }
            @Override public void mouseReleased(MouseEvent e) { showContext(e); }
        });
    }

    private static final class BootSplash extends JWindow {
        BootSplash() {
            final Image splashImage;
            Image loaded=null;
            try {
                Path imagePath=Paths.get("/usr/share/genios/boot/genios-splash.png");
                if(Files.isRegularFile(imagePath)) loaded=javax.imageio.ImageIO.read(imagePath.toFile());
            } catch(Exception ignored) {}
            splashImage=loaded;
            JPanel panel = new JPanel(new BorderLayout(12, 14)) {
                @Override protected void paintComponent(Graphics graphics) {
                    super.paintComponent(graphics);
                    Graphics2D g=(Graphics2D)graphics.create();
                    if(splashImage!=null) {
                        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        g.drawImage(splashImage,0,0,getWidth(),getHeight(),this);
                        g.setColor(new Color(3,8,18,115));g.fillRect(0,0,getWidth(),getHeight());
                    } else {
                        g.setPaint(new GradientPaint(0,0,new Color(4,8,24),getWidth(),getHeight(),new Color(35,12,68)));
                        g.fillRect(0,0,getWidth(),getHeight());
                        g.setColor(new Color(104,74,220,130));
                        g.setStroke(new BasicStroke(2.0f));
                        g.drawArc(getWidth()/2-105,35,210,150,15,150);
                        g.setColor(new Color(75,210,255,110));
                        g.drawArc(getWidth()/2-88,52,176,116,15,150);
                    }
                    g.dispose();
                }
            };
            panel.setBorder(new EmptyBorder(24,32,24,32));
            panel.setOpaque(false);
            JLabel logo=new JLabel("GENI·OS  /  NEBULA",SwingConstants.CENTER);
            logo.setForeground(new Color(245,155,255));
            logo.setFont(new Font("SansSerif",Font.BOLD,25));
            JLabel status=new JLabel("Préparation de votre espace de travail…",SwingConstants.CENTER);
            status.setForeground(TEXT);
            JProgressBar progress=new JProgressBar();
            progress.setIndeterminate(true);
            progress.setForeground(new Color(180,75,255));
            progress.setBackground(new Color(22,28,52));
            panel.add(logo,BorderLayout.CENTER);
            panel.add(status,BorderLayout.SOUTH);
            panel.add(progress,BorderLayout.NORTH);
            setContentPane(panel);
            setSize(520,230);
            setLocationRelativeTo(null);
            setAlwaysOnTop(true);
        }
    }

    private void applyWallpaper(Path selected) {
        try {
            Path real=selected.toRealPath();
            desktop.setWallpaper(real);
            Files.createDirectories(ROOT.resolve("Settings"));
            Files.writeString(ROOT.resolve("Settings/wallpaper.path"),real.toString(),StandardCharsets.UTF_8);
            System.out.println("[WALLPAPER] Fond appliqué: "+real);
        } catch(Exception ex) { error(ex); }
    }

    private void chooseWallpaper() {
        Path bundled=Paths.get("/usr/share/genios/wallpapers");
        Path userPictures=HOME.resolve("Pictures");
        List<Path> images=new ArrayList<>();
        for(Path folder:List.of(bundled,userPictures)) {
            if(!Files.isDirectory(folder)) continue;
            try(java.util.stream.Stream<Path> stream=Files.list(folder)) {
                stream.filter(Files::isRegularFile)
                        .filter(p->p.getFileName().toString().matches("(?i).+\\.(png|jpe?g|gif|bmp|webp)"))
                        .forEach(images::add);
            } catch(IOException ex) { System.err.println("[WALLPAPER] Lecture impossible: "+ex.getMessage()); }
        }
        images.sort(Comparator.comparing(p->p.getFileName().toString().toLowerCase(Locale.ROOT)));
        if(images.isEmpty()) {
            JOptionPane.showMessageDialog(frame,"Aucun fond d’écran trouvé dans les dossiers GeniOS ou Images.",
                    "Fonds d’écran",JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        JDialog dialog=new JDialog(frame,"Choisir un fond d’écran",true);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        JPanel grid=new JPanel(new GridLayout(0,4,12,12));
        grid.setBackground(BG);
        grid.setBorder(new EmptyBorder(14,14,14,14));
        final Path[] selected={null};
        final JButton[] selectedButton={null};
        for(Path imagePath:images) {
            try {
                BufferedImage source=javax.imageio.ImageIO.read(imagePath.toFile());
                if(source==null) continue;
                int tw=156,th=94;
                double scale=Math.max((double)tw/source.getWidth(),(double)th/source.getHeight());
                int sw=(int)Math.ceil(source.getWidth()*scale),sh=(int)Math.ceil(source.getHeight()*scale);
                Image scaled=source.getScaledInstance(sw,sh,Image.SCALE_SMOOTH);
                BufferedImage thumb=new BufferedImage(tw,th,BufferedImage.TYPE_INT_RGB);
                Graphics2D tg=thumb.createGraphics();
                tg.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                tg.drawImage(scaled,(tw-sw)/2,(th-sh)/2,null); tg.dispose();
                JButton tile=new JButton(new ImageIcon(thumb));
                tile.setPreferredSize(new Dimension(tw,th));
                tile.setToolTipText("Sélectionner ce fond d’écran");
                tile.setBackground(PANEL); tile.setOpaque(true);
                tile.setBorder(new LineBorder(new Color(56,189,248,90),2,true));
                tile.setFocusPainted(false);
                tile.addActionListener(e->{
                    selected[0]=imagePath;
                    if(selectedButton[0]!=null) selectedButton[0].setBorder(new LineBorder(new Color(56,189,248,90),2,true));
                    selectedButton[0]=tile;
                    tile.setBorder(new LineBorder(CYAN,3,true));
                });
                if(selected[0]==null) { selected[0]=imagePath; selectedButton[0]=tile; tile.setBorder(new LineBorder(CYAN,3,true)); }
                grid.add(tile);
            } catch(Exception ex) { System.err.println("[WALLPAPER] Miniature ignorée: "+imagePath); }
        }
        JScrollPane scroll=new JScrollPane(grid);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(BG);
        JPanel buttons=new JPanel(new FlowLayout(FlowLayout.RIGHT,10,10));
        buttons.setBackground(BG);
        JButton cancel=button("Annuler"), apply=button("Appliquer");
        cancel.addActionListener(e->dialog.dispose());
        apply.addActionListener(e->{if(selected[0]!=null)applyWallpaper(selected[0]);dialog.dispose();});
        buttons.add(cancel); buttons.add(apply);
        dialog.add(scroll,BorderLayout.CENTER); dialog.add(buttons,BorderLayout.SOUTH);
        dialog.setSize(740,520); dialog.setMinimumSize(new Dimension(520,360)); dialog.setLocationRelativeTo(frame);
        dialog.setVisible(true);
    }
    private void rebuildTaskApps() {
        taskApps.removeAll();
        for (Map.Entry<String,JInternalFrame> entry: windows.entrySet()) {
            JInternalFrame w=entry.getValue();
            if (!w.isDisplayable()) continue;
            JButton b=button(w.getTitle());
            b.addActionListener(e->{w.setVisible(true);try{w.setIcon(false);w.setSelected(true);}catch(Exception ignored){}});
            taskApps.add(b);
        }
        taskApps.revalidate(); taskApps.repaint();
    }

    private JPanel appPanel() {
        JPanel p = new JPanel(new BorderLayout(0,8)); p.setBackground(BG); p.setBorder(new EmptyBorder(10,10,10,10)); return p;
    }
    private void styleTable(JTable t) {
        t.setBackground(PANEL); t.setForeground(TEXT); t.setGridColor(new Color(56,189,248,35));
        t.setSelectionBackground(new Color(2,132,199,120)); t.setSelectionForeground(Color.WHITE);
        t.setRowHeight(28); t.getTableHeader().setBackground(PANEL2); t.getTableHeader().setForeground(CYAN);
    }

    private Path trashRoot() { return HOME.resolve(".local/share/Trash"); }
    private Path trashFilesDir() { return trashRoot().resolve("files"); }
    private Path trashInfoDir() { return trashRoot().resolve("info"); }

    /** Opens the user's XDG-compatible trash folder in the native file explorer. */
    private void openTrash() {
        try {
            Files.createDirectories(trashFilesDir());
            Files.createDirectories(trashInfoDir());
            openExplorer(trashFilesDir());
        } catch (IOException ex) { error(ex); }
    }

    private boolean isInsideTrash(Path path) {
        return path != null && path.toAbsolutePath().normalize()
                .startsWith(trashFilesDir().toAbsolutePath().normalize());
    }

    /** Move a user file to the XDG trash instead of destroying it immediately. */
    private void moveToTrash(Path source) throws IOException {
        Path original = source.toAbsolutePath().normalize();
        if (!safePath(original) || original.equals(HOME) || original.equals(APPS)
                || original.equals(Paths.get("/mnt")) || original.equals(Paths.get("/media")))
            throw new IOException("Cet emplacement ne peut pas être envoyé à la corbeille.");
        if (Files.isSymbolicLink(source))
            throw new IOException("Les liens symboliques ne peuvent pas être déplacés dans la corbeille.");
        Files.createDirectories(trashFilesDir());
        Files.createDirectories(trashInfoDir());
        String base = source.getFileName().toString();
        Path destination = trashFilesDir().resolve(base);
        int suffix = 1;
        while (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)
                || Files.exists(trashInfoDir().resolve(destination.getFileName() + ".trashinfo")))
            destination = trashFilesDir().resolve(base + " (" + suffix++ + ")");
        if (Files.getFileStore(original).equals(Files.getFileStore(trashFilesDir()))) {
            Files.move(original, destination);
        } else {
            copyTree(original, destination);
            deleteTree(original);
        }
        String encodedPath = original.toUri().getRawPath();
        String deletionDate = java.time.LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"));
        String metadata = "[Trash Info]\nPath=" + encodedPath
                + "\nDeletionDate=" + deletionDate + "\n";
        Files.writeString(trashInfoDir().resolve(destination.getFileName() + ".trashinfo"),
                metadata, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
    }

    private void restoreFromTrash(Path trashed) throws IOException {
        if (!isInsideTrash(trashed)) throw new IOException("Cet élément n'est pas dans la corbeille.");
        Path info = trashInfoDir().resolve(trashed.getFileName() + ".trashinfo");
        Path original = null;
        if (Files.isRegularFile(info)) {
            for (String line : Files.readAllLines(info, StandardCharsets.UTF_8)) {
                if (line.startsWith("Path=")) {
                    String decoded = java.net.URLDecoder.decode(line.substring(5), StandardCharsets.UTF_8);
                    original = Paths.get(decoded).toAbsolutePath().normalize();
                    break;
                }
            }
        }
        if (original == null || !safePath(original)) original = HOME.resolve(trashed.getFileName());
        Path parent = original.getParent();
        if (parent == null || !safePath(parent)) throw new IOException("Emplacement d'origine non autorisé.");
        Files.createDirectories(parent);
        Path destination = original;
        int suffix = 1;
        while (Files.exists(destination, LinkOption.NOFOLLOW_LINKS))
            destination = parent.resolve(original.getFileName() + " (restauré " + suffix++ + ")");
        if (Files.getFileStore(trashed).equals(Files.getFileStore(parent))) {
            Files.move(trashed, destination);
        } else {
            copyTree(trashed, destination);
            deleteTree(trashed);
        }
        Files.deleteIfExists(info);
    }

    private void emptyTrash() {
        if (JOptionPane.showConfirmDialog(frame,
                "Supprimer définitivement tous les éléments de la corbeille ?",
                "Vider la corbeille", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE)
                != JOptionPane.YES_OPTION) return;
        try {
            if (Files.isDirectory(trashFilesDir()))
                try (DirectoryStream<Path> entries = Files.newDirectoryStream(trashFilesDir())) {
                    for (Path entry : entries) deleteTree(entry);
                }
            if (Files.isDirectory(trashInfoDir()))
                try (DirectoryStream<Path> entries = Files.newDirectoryStream(trashInfoDir())) {
                    for (Path entry : entries) Files.deleteIfExists(entry);
                }
        } catch (IOException ex) { error(ex); }
    }

    private void openExplorer(Path initial) {
        Path start = safePath(initial) ? initial : HOME;
        JInternalFrame w = createWindow("explorer","Explorateur de fichiers",820,560);
        w.getContentPane().removeAll();
        ExplorerPanel explorer = new ExplorerPanel(start);
        w.add(explorer); w.revalidate(); w.repaint();
    }

    private final class ExplorerPanel extends JPanel {
        private Path current;
        private final Deque<Path> backHistory = new ArrayDeque<>();
        private final Deque<Path> forwardHistory = new ArrayDeque<>();
        private boolean historyNavigation = false;
        private boolean showHiddenEntries = false;
        private String sortMode = "Nom";
        private Point selectionDragStart;
        private boolean marqueeSelecting = false;
        private final JTextField location = new JTextField();
        private final JPanel breadcrumbBar = new JPanel(new FlowLayout(FlowLayout.LEFT,2,0));
        private final JTextField search = new JTextField();
        private final DefaultListModel<Path> model = new DefaultListModel<>();
        private final JList<Path> list = new JList<>(model);
        private final CardLayout centerLayout = new CardLayout();
        private final JPanel centerCards = new JPanel(centerLayout);
        private final JPanel homeDashboard = new JPanel(new BorderLayout(10,12));
        private final JScrollPane listScroll = new JScrollPane(list);
        private String searchQuery = "";
        private final JLabel status = new JLabel("Prêt");
        private final JComboBox<String> view = new JComboBox<>(new String[]{"Icônes","Liste","Détails"});
        private final JComboBox<String> category = new JComboBox<>(new String[]{"Tous les fichiers","Dossiers","Documents","Images","Audio","Vidéos","Applications .MDC","Autres"});
        private final List<Path> allEntries = new ArrayList<>();
        private final List<JButton> folderActionButtons = new ArrayList<>();
        private JButton homeRefreshButton;
        ExplorerPanel(Path start) {
            super(new BorderLayout(6,6)); setBackground(BG); setBorder(new EmptyBorder(8,8,8,8));
            JPanel top = new JPanel(new BorderLayout(6,0)); top.setOpaque(false);
            JPanel nav = new JPanel(new FlowLayout(FlowLayout.LEFT,4,0)); nav.setOpaque(false);
            JButton back=button("←"), forward=button("→"), up=button("↑"), home=button("⌂ Interne"), external=button("▣ Externe"), refresh=button("↻");
            back.setToolTipText("Précédent");forward.setToolTipText("Suivant");up.setToolTipText("Dossier parent");refresh.setToolTipText("Actualiser");
            nav.add(back);nav.add(forward);nav.add(up);nav.add(home);nav.add(external);nav.add(refresh);
            location.setText(start.toString()); location.setBackground(PANEL); location.setForeground(TEXT); location.setCaretColor(CYAN);
            search.setToolTipText("Rechercher dans ce dossier");
            search.setBackground(PANEL);search.setForeground(TEXT);search.setCaretColor(CYAN);
            JPanel address=new JPanel(new BorderLayout(5,3));address.setOpaque(false);
            breadcrumbBar.setOpaque(false);
            address.add(breadcrumbBar,BorderLayout.NORTH);
            address.add(location,BorderLayout.CENTER);address.add(search,BorderLayout.EAST);
            JPanel tools=new JPanel(new FlowLayout(FlowLayout.RIGHT,5,0));tools.setOpaque(false);
            category.setToolTipText("Filtrer les fichiers par type");tools.add(category);tools.add(view);
            JButton searchButton=button("⌕");searchButton.setToolTipText("Rechercher dans le dossier");
            searchButton.addActionListener(e->{search.requestFocusInWindow();search.selectAll();});
            JButton moreButton=button("⋮");moreButton.setToolTipText("Plus d’options");
            moreButton.addActionListener(e->showExplorerMenu(moreButton));
            tools.add(searchButton);tools.add(moreButton);
            top.add(nav,BorderLayout.WEST);top.add(address,BorderLayout.CENTER);top.add(tools,BorderLayout.EAST);
            add(top,BorderLayout.NORTH);
            list.setBackground(PANEL);list.setForeground(TEXT);list.setSelectionBackground(new Color(2,132,199,130));list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
            // Fixed four-row icon grid; the scroll pane remains usable by wheel,
            // scrollbar and keyboard when the folder contains more than 16 items.
            list.setLayoutOrientation(JList.HORIZONTAL_WRAP);list.setVisibleRowCount(4);
            list.setFixedCellWidth(132);list.setFixedCellHeight(106);
            list.setDragEnabled(true);
            list.setFocusable(true);
            listScroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
            listScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
            listScroll.addMouseWheelListener(e -> {
                JScrollBar bar=listScroll.getVerticalScrollBar();
                bar.setValue(bar.getValue()+e.getUnitsToScroll()*bar.getUnitIncrement());
            });
            list.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_DOWN,0),"files-page-down");
            list.getActionMap().put("files-page-down",new AbstractAction(){public void actionPerformed(ActionEvent e){JScrollBar bar=listScroll.getVerticalScrollBar();bar.setValue(bar.getValue()+bar.getBlockIncrement(1));}});
            list.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP,0),"files-page-up");
            list.getActionMap().put("files-page-up",new AbstractAction(){public void actionPerformed(ActionEvent e){JScrollBar bar=listScroll.getVerticalScrollBar();bar.setValue(bar.getValue()-bar.getBlockIncrement(-1));}});
            list.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_DOWN,0),"files-down");
            list.getActionMap().put("files-down",new AbstractAction(){public void actionPerformed(ActionEvent e){int n=list.getSelectedIndex();if(n<0)n=0;else n=Math.min(model.size()-1,n+4);list.setSelectedIndex(n);list.ensureIndexIsVisible(n);}});
            list.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_UP,0),"files-up");
            list.getActionMap().put("files-up",new AbstractAction(){public void actionPerformed(ActionEvent e){int n=list.getSelectedIndex();if(n<0)n=0;else n=Math.max(0,n-4);list.setSelectedIndex(n);list.ensureIndexIsVisible(n);}});
            list.setCellRenderer(iconRenderer());
            homeDashboard.setOpaque(false);
            centerCards.setOpaque(false);
            centerCards.add(buildHomeDashboard(),"home");
            centerCards.add(listScroll,"files");

            JPanel sidebar=new JPanel();
            sidebar.setLayout(new BoxLayout(sidebar,BoxLayout.Y_AXIS));
            sidebar.setBackground(new Color(7,14,29));
            sidebar.setBorder(new EmptyBorder(12,9,12,9));
            sidebar.setPreferredSize(new Dimension(178,100));
            JLabel sideTitle=new JLabel("  EMPLACEMENTS");
            sideTitle.setForeground(new Color(125,190,225));
            sideTitle.setFont(new Font("SansSerif",Font.BOLD,11));
            sideTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
            sidebar.add(sideTitle); sidebar.add(Box.createVerticalStrut(10));
            String[][] places={
                {"⌂","Accueil",HOME.toString()},
                {"▣","Bureau",HOME.resolve("Desktop").toString()},
                {"▤","Documents",HOME.resolve("Documents").toString()},
                {"⬇","Téléchargements",HOME.resolve("Downloads").toString()},
                {"▧","Images",HOME.resolve("Pictures").toString()},
                {"♫","Musique",HOME.resolve("Music").toString()},
                {"▶","Vidéos",HOME.resolve("Videos").toString()},
                {"◇","Applications MDC",APPS.toString()}
            };
            for(String[] place:places) {
                JButton navButton=new JButton(place[0]+"  "+place[1]);
                navButton.setHorizontalAlignment(SwingConstants.LEFT);
                navButton.setForeground(TEXT); navButton.setBackground(new Color(12,25,44));
                navButton.setBorder(new EmptyBorder(9,10,9,6)); navButton.setFocusPainted(false);
                navButton.setMaximumSize(new Dimension(Integer.MAX_VALUE,38));
                navButton.setAlignmentX(Component.LEFT_ALIGNMENT);
                Path destination=Paths.get(place[2]);
                navButton.addActionListener(e->navigate(destination));
                sidebar.add(navButton); sidebar.add(Box.createVerticalStrut(4));
            }
            sidebar.add(Box.createVerticalStrut(14));
            JLabel storageTitle=new JLabel("  STOCKAGE");
            storageTitle.setForeground(new Color(125,190,225));
            storageTitle.setFont(new Font("SansSerif",Font.BOLD,11));
            storageTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
            sidebar.add(storageTitle); sidebar.add(Box.createVerticalStrut(8));
            try {
                Files.createDirectories(HOME);
                java.nio.file.FileStore store=Files.getFileStore(HOME);
                long total=store.getTotalSpace(),free=store.getUsableSpace();
                JLabel storage=new JLabel("<html><div style='width:145px'>Interne<br>"+formatSize(total-free)+" utilisés / "+formatSize(total)+"<br>"+formatSize(free)+" libres</div></html>");
                storage.setForeground(new Color(175,205,225));
                storage.setAlignmentX(Component.LEFT_ALIGNMENT);
                sidebar.add(storage);
            } catch(IOException ignored) {}
            JButton externalVolumes=button("▣  Disques externes");
            externalVolumes.setAlignmentX(Component.LEFT_ALIGNMENT);
            externalVolumes.addActionListener(e->showExternalVolumes(externalVolumes,this::navigate));
            sidebar.add(Box.createVerticalStrut(8)); sidebar.add(externalVolumes);

            JSplitPane explorerSplit=new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,sidebar,centerCards);
            explorerSplit.setDividerLocation(188);
            explorerSplit.setDividerSize(1);
            explorerSplit.setBorder(null);
            explorerSplit.setOpaque(false);
            add(explorerSplit,BorderLayout.CENTER);
            JPanel bottom = new JPanel(new BorderLayout(8,0));bottom.setOpaque(false);
            JPanel fileActions=new JPanel(new FlowLayout(FlowLayout.LEFT,5,0));fileActions.setOpaque(false);
            JButton folder=button("+ Dossier"), file=button("+ Fichier"), rename=button("Renommer"), delete=button("Supprimer"), copy=button("Copier"), cut=button("Couper"), paste=button("Coller"), open=button("Ouvrir"), properties=button("Propriétés"), selectAll=button("Tout sélectionner");
            folderActionButtons.addAll(List.of(folder,file,rename,delete,copy,cut,paste,open,properties,selectAll));
            for(JButton b:folderActionButtons)fileActions.add(b);
            homeRefreshButton=button("↻");
            homeRefreshButton.setFont(homeRefreshButton.getFont().deriveFont(Font.BOLD,20f));
            homeRefreshButton.setToolTipText("Actualiser l’accueil et les stockages");
            homeRefreshButton.addActionListener(e->refreshHomeDashboard());
            JPanel rightActions=new JPanel(new FlowLayout(FlowLayout.RIGHT,4,0));rightActions.setOpaque(false);
            JButton addButton=button("+");
            addButton.setFont(addButton.getFont().deriveFont(Font.BOLD,20f));
            addButton.setToolTipText("Créer un dossier ou un fichier");
            addButton.addActionListener(e->showCreateMenu(addButton));
            folderActionButtons.add(addButton);
            rightActions.add(addButton);rightActions.add(homeRefreshButton);
            bottom.add(fileActions,BorderLayout.WEST);bottom.add(status,BorderLayout.CENTER);bottom.add(rightActions,BorderLayout.EAST);
            add(bottom,BorderLayout.SOUTH);
            back.addActionListener(e->navigateHistory(false));
            forward.addActionListener(e->navigateHistory(true));
            up.addActionListener(e->navigate(current==null?HOME:current.getParent()));
            home.addActionListener(e->navigate(HOME));
            external.addActionListener(e->showExternalVolumes(external,this::navigate));
            refresh.addActionListener(e->refresh());
            location.addActionListener(e->navigate(Paths.get(location.getText().trim())));
            search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener(){
                public void insertUpdate(javax.swing.event.DocumentEvent e){searchQuery=search.getText().trim().toLowerCase(Locale.ROOT);applyCategory();}
                public void removeUpdate(javax.swing.event.DocumentEvent e){searchQuery=search.getText().trim().toLowerCase(Locale.ROOT);applyCategory();}
                public void changedUpdate(javax.swing.event.DocumentEvent e){searchQuery=search.getText().trim().toLowerCase(Locale.ROOT);applyCategory();}
            });
            folder.addActionListener(e->createEntry(true));file.addActionListener(e->createEntry(false));
            rename.addActionListener(e->renameSelected());delete.addActionListener(e->deleteSelected());
            copy.addActionListener(e->{clipboardPaths=new ArrayList<>(list.getSelectedValuesList());clipboardCut=false;status.setText(clipboardPaths.size()+" élément(s) copié(s)");});
            cut.addActionListener(e->{clipboardPaths=new ArrayList<>(list.getSelectedValuesList());clipboardCut=true;status.setText(clipboardPaths.size()+" élément(s) à déplacer");});
            paste.addActionListener(e->paste());open.addActionListener(e->openSelected());properties.addActionListener(e->showProperties());
            selectAll.addActionListener(e->{if(model.size()>0)list.setSelectionInterval(0,model.size()-1);});
            list.addMouseListener(new MouseAdapter(){
                public void mouseClicked(MouseEvent e){if(e.getClickCount()==2)openSelected();}
                public void mousePressed(MouseEvent e){
                    if(SwingUtilities.isRightMouseButton(e)){context(e.getX(),e.getY());return;}
                    if(SwingUtilities.isLeftMouseButton(e)){
                        int row=list.locationToIndex(e.getPoint());
                        boolean onItem=row>=0&&list.getCellBounds(row,row)!=null&&list.getCellBounds(row,row).contains(e.getPoint());
                        if(!onItem){selectionDragStart=e.getPoint();marqueeSelecting=true;list.clearSelection();}
                        else marqueeSelecting=false;
                    }
                }
                public void mouseDragged(MouseEvent e){
                    if(!marqueeSelecting||selectionDragStart==null)return;
                    Rectangle area=new Rectangle(selectionDragStart);
                    area.add(e.getPoint());
                    list.clearSelection();
                    for(int i=0;i<model.size();i++){
                        Rectangle cell=list.getCellBounds(i,i);
                        if(cell!=null&&area.intersects(cell))list.addSelectionInterval(i,i);
                    }
                }
                public void mouseReleased(MouseEvent e){marqueeSelecting=false;selectionDragStart=null;}
            });
            list.setTransferHandler(new TransferHandler(){
                @Override public boolean canImport(TransferSupport support){
                    return support.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
                }
                @Override public boolean importData(TransferSupport support){
                    if(!canImport(support))return false;
                    try{
                        Path destination=current;
                        if(support.isDrop()){
                            Point point=support.getDropLocation().getDropPoint();
                            int row=list.locationToIndex(point);
                            if(row>=0){
                                Path candidate=model.getElementAt(row);
                                Rectangle bounds=list.getCellBounds(row,row);
                                if(bounds!=null&&bounds.contains(point)&&Files.isDirectory(candidate))destination=candidate;
                            }
                        }
                        destination=destination.toRealPath();
                        if(!safePath(destination))throw new IOException("Destination non autorisée.");
                        @SuppressWarnings("unchecked")
                        List<File> files=(List<File>)support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                        boolean move=support.isDrop()&&support.getDropAction()==MOVE;
                        for(File file:files){
                            Path source=file.toPath().toRealPath();
                            if(!safePath(source))throw new IOException("Source non autorisée : "+source);
                            if(Files.isDirectory(source)&&destination.startsWith(source))
                                throw new IOException("Impossible de déposer un dossier dans lui-même.");
                            Path target=destination.resolve(source.getFileName()).normalize();
                            if(!target.getParent().equals(destination))throw new IOException("Destination invalide.");
                            if(Files.exists(target,LinkOption.NOFOLLOW_LINKS))
                                throw new IOException("Un élément existe déjà : "+target.getFileName());
                            if(move)movePath(source,target);else copyTree(source,target);
                        }
                        refresh();
                        return true;
                    }catch(Exception ex){error(ex);return false;}
                }
                @Override public int getSourceActions(JComponent component){return COPY_OR_MOVE;}
                @Override protected Transferable createTransferable(JComponent component){
                    List<Path> selected=list.getSelectedValuesList();
                    List<File> files=new ArrayList<>();
                    for(Path path:selected)files.add(path.toFile());
                    return new java.awt.datatransfer.Transferable(){
                        public DataFlavor[] getTransferDataFlavors(){return new DataFlavor[]{DataFlavor.javaFileListFlavor};}
                        public boolean isDataFlavorSupported(DataFlavor flavor){return DataFlavor.javaFileListFlavor.equals(flavor);}
                        public Object getTransferData(DataFlavor flavor)throws UnsupportedFlavorException{
                            if(!isDataFlavorSupported(flavor))throw new UnsupportedFlavorException(flavor);
                            return files;
                        }
                    };
                }
            });
            // Native Swing drag support is enabled on the JList; empty-space drags
            // are reserved for rectangular multi-selection above.
            view.addActionListener(e->{
                int mode=view.getSelectedIndex();
                boolean icons=mode==0, details=mode==2;
                list.setLayoutOrientation(icons?JList.HORIZONTAL_WRAP:JList.VERTICAL);
                list.setVisibleRowCount(icons?4:-1);
                list.setFixedCellWidth(icons?132:-1);
                list.setFixedCellHeight(icons?106:details?42:34);
                list.setCellRenderer(icons?iconRenderer():details?detailsRenderer():listRenderer());
            });
            category.addActionListener(e->applyCategory());
            bindListShortcut("ctrl shift N","new-folder",()->createEntry(true));
            bindListShortcut("ctrl C","copy-files",()->{clipboardPaths=new ArrayList<>(list.getSelectedValuesList());clipboardCut=false;});
            bindListShortcut("ctrl X","cut-files",()->{clipboardPaths=new ArrayList<>(list.getSelectedValuesList());clipboardCut=true;});
            bindListShortcut("ctrl V","paste-files",this::paste);
            bindListShortcut("ctrl A","select-all",()->{if(model.size()>0)list.setSelectionInterval(0,model.size()-1);});
            bindListShortcut("F2","rename",this::renameSelected);
            bindListShortcut("DELETE","delete",this::deleteSelected);
            bindListShortcut("shift DELETE","permanent-delete",this::deletePermanentlySelected);
            bindListShortcut("F5","refresh",this::refresh);
            bindListShortcut("ctrl shift H","toggle-hidden",()->{showHiddenEntries=!showHiddenEntries;refresh();});
            bindListShortcut("ctrl N","new-window",()->openExplorer(current));
            bindListShortcut("ctrl alt N","new-file",()->createEntry(false));
            bindListShortcut("ctrl F","find",()->{search.requestFocusInWindow();search.selectAll();});
            bindListShortcut("ctrl L","location",()->{location.requestFocusInWindow();location.selectAll();});
            bindListShortcut("alt UP","parent",()->navigate(current==null?HOME:current.getParent()));
            bindListShortcut("alt LEFT","back-parent",()->navigate(current==null?HOME:current.getParent()));
            bindListShortcut("BACK_SPACE","parent-backspace",()->navigate(current==null?HOME:current.getParent()));
            bindListShortcut("ENTER","open",this::openSelected);
            bindListShortcut("alt ENTER","properties",this::showProperties);
            bindListShortcut("ESCAPE","clear-search",()->{
                if(!search.getText().isEmpty())search.setText("");
                list.clearSelection();list.requestFocusInWindow();
            });
            navigate(start);
        }
        private JPanel buildHomeDashboard(){
            JPanel page=new JPanel();
            page.setLayout(new BoxLayout(page,BoxLayout.Y_AXIS));
            page.setOpaque(false);
            page.setBorder(new EmptyBorder(4,4,12,4));

            // Four user media categories only: Android/APK applications are deliberately excluded.
            JPanel categories=new JPanel(new GridLayout(1,4,9,9));
            categories.setOpaque(false);
            categories.setAlignmentX(Component.LEFT_ALIGNMENT);
            String[] names={"Images","Musique","Vidéos","Documents"};
            String[] dirs={"Pictures","Music","Videos","Documents"};
            String[] glyphs={"▧","♫","▷","▤"};
            for(int i=0;i<names.length;i++){
                final String label=names[i], dir=dirs[i];
                JButton card=new JButton("<html><div style='font-size:27px;color:#38bdf8'>"+glyphs[i]
                        +"</div><div>"+label+"</div><div style='font-size:11px;color:#a5b4fc'>"
                        +countCategory(label)+" éléments</div></html>");
                card.setPreferredSize(new Dimension(125,98));
                card.setBackground(PANEL2);card.setForeground(TEXT);card.setFocusPainted(false);
                card.setBorder(new CompoundBorder(new LineBorder(new Color(56,189,248,65),1,true),new EmptyBorder(8,5,8,5)));
                card.addActionListener(e->{Path target=HOME.resolve(dir);try{Files.createDirectories(target);}catch(IOException ignored){}navigate(target);});
                categories.add(card);
            }
            page.add(categories);
            page.add(Box.createVerticalStrut(14));

            JPanel storageSection=new JPanel();
            storageSection.setLayout(new BoxLayout(storageSection,BoxLayout.Y_AXIS));
            storageSection.setOpaque(false);
            storageSection.setAlignmentX(Component.LEFT_ALIGNMENT);
            storageSection.add(buildStorageCard(HOME,"Stockage interne",true));
            for(Path volume:mountedExternalRoots())
                storageSection.add(buildStorageCard(volume,"Stockage externe — "+volume.getFileName(),false));
            page.add(storageSection);
            page.add(Box.createVerticalStrut(14));

            JPanel lower=new JPanel(new GridLayout(1,2,10,0));
            lower.setOpaque(false);
            lower.setAlignmentX(Component.LEFT_ALIGNMENT);
            JPanel toolsBody=new JPanel();
            toolsBody.setLayout(new BoxLayout(toolsBody,BoxLayout.Y_AXIS));
            toolsBody.setBackground(PANEL2);
            toolsBody.setBorder(new EmptyBorder(8,10,10,10));
            JButton network=button("⌁  Réseau et connexions");
            network.setHorizontalAlignment(SwingConstants.LEFT);
            network.setMaximumSize(new Dimension(Integer.MAX_VALUE,34));
            network.addActionListener(e->openSettings());
            toolsBody.add(network);
            JButton sendFiles=button("⇧  Send Files");
            sendFiles.setHorizontalAlignment(SwingConstants.LEFT);
            sendFiles.setMaximumSize(new Dimension(Integer.MAX_VALUE,34));
            sendFiles.addActionListener(e->openSendFiles());
            toolsBody.add(sendFiles);
            JButton recycle=button("♲  Corbeille");
            recycle.setHorizontalAlignment(SwingConstants.LEFT);
            recycle.setMaximumSize(new Dimension(Integer.MAX_VALUE,34));
            recycle.addActionListener(e->openTrash());
            toolsBody.add(recycle);
            JPanel tools=collapsibleSection("Tools",toolsBody,true);

            JPanel bookmarksBody=new JPanel();
            bookmarksBody.setLayout(new BoxLayout(bookmarksBody,BoxLayout.Y_AXIS));
            bookmarksBody.setBackground(PANEL2);
            bookmarksBody.setBorder(new EmptyBorder(8,10,10,10));
            addQuickLink(bookmarksBody,"Téléchargements",HOME.resolve("Downloads"));
            addQuickLink(bookmarksBody,"Documents",HOME.resolve("Documents"));
            addQuickLink(bookmarksBody,"Images",HOME.resolve("Pictures"));
            addQuickLink(bookmarksBody,"Musique",HOME.resolve("Music"));
            addQuickLink(bookmarksBody,"Vidéos",HOME.resolve("Videos"));
            List<Path> savedBookmarks=loadBookmarks();
            if(savedBookmarks.isEmpty()){
                for(Path target:List.of(HOME.resolve("Downloads"),HOME.resolve("Documents"),HOME.resolve("Pictures"),HOME.resolve("Music"),HOME.resolve("Videos")))
                    addQuickLink(bookmarksBody,target.getFileName().toString(),target);
            }else{
                for(Path target:savedBookmarks)addQuickLink(bookmarksBody,target.getFileName().toString(),target);
            }
            for(Path volume:mountedExternalRoots())
                addQuickLink(bookmarksBody,"Stockage externe — "+volume.getFileName(),volume);
            JPanel bookmarks=collapsibleSection("Bookmarks",bookmarksBody,true);
            lower.add(tools);lower.add(bookmarks);
            page.add(lower);
            return page;
        }

        private JPanel collapsibleSection(String title,JComponent content,boolean expanded){
            JPanel section=new JPanel(new BorderLayout(0,4));
            section.setBackground(PANEL2);
            section.setBorder(new CompoundBorder(new LineBorder(new Color(56,189,248,55),1,true),new EmptyBorder(7,8,7,8)));
            JButton heading=new JButton((expanded?"▾  ":"▸  ")+title);
            heading.setHorizontalAlignment(SwingConstants.LEFT);
            heading.setForeground(CYAN);heading.setBackground(PANEL2);heading.setFocusPainted(false);
            heading.setBorder(new EmptyBorder(5,4,5,4));
            content.setVisible(expanded);
            heading.addActionListener(e->{boolean visible=!content.isVisible();content.setVisible(visible);
                heading.setText((visible?"▾  ":"▸  ")+title);section.revalidate();section.repaint();});
            section.add(heading,BorderLayout.NORTH);
            section.add(content,BorderLayout.CENTER);
            return section;
        }

        private JPanel buildStorageCard(Path root,String title,boolean internal){
            JPanel card=new JPanel(new BorderLayout(12,6));
            card.setBackground(PANEL);
            card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            card.setBorder(new CompoundBorder(new LineBorder(new Color(56,189,248,65),1,true),new EmptyBorder(12,14,12,14)));
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE,94));
            card.setAlignmentX(Component.LEFT_ALIGNMENT);
            long total=0,free=0;
            try{FileStore store=Files.getFileStore(root);total=store.getTotalSpace();free=store.getUsableSpace();}
            catch(IOException ignored){}
            long used=Math.max(0,total-free);
            JLabel icon=new JLabel(internal?"▣":"▤");
            icon.setForeground(CYAN);icon.setFont(icon.getFont().deriveFont(Font.BOLD,25f));
            JLabel name=new JLabel(title);name.setForeground(TEXT);name.setFont(name.getFont().deriveFont(Font.BOLD,13f));
            JLabel amount=new JLabel(formatSize(used)+" / "+formatSize(total));
            amount.setForeground(TEXT);
            JPanel labels=new JPanel(new BorderLayout(0,5));labels.setOpaque(false);
            labels.add(name,BorderLayout.NORTH);labels.add(amount,BorderLayout.SOUTH);
            JProgressBar bar=new JProgressBar(0,100);
            int percent=total<=0?0:(int)Math.min(100,used*100.0/total);
            bar.setValue(percent);bar.setForeground(CYAN);bar.setBackground(PANEL2);
            bar.setStringPainted(true);bar.setString(percent+" %");
            card.add(icon,BorderLayout.WEST);card.add(labels,BorderLayout.CENTER);card.add(bar,BorderLayout.SOUTH);
            MouseAdapter openVolume=new MouseAdapter(){@Override public void mouseClicked(MouseEvent e){navigate(root);}};
            for(Component component:List.of(card,icon,labels,name,amount,bar))component.addMouseListener(openVolume);
            card.setToolTipText("Ouvrir "+root);
            return card;
        }

        private void refreshHomeDashboard(){
            try{Files.createDirectories(HOME.resolve("Downloads"));}catch(Exception ignored){}
            if(centerCards.getComponentCount()>0)centerCards.remove(0);
            centerCards.add(buildHomeDashboard(),"home");
            centerCards.revalidate();centerCards.repaint();
            if(current!=null&&current.equals(HOME))centerLayout.show(centerCards,"home");
            status.setText("Accueil actualisé — stockages et compteurs mis à jour");
        }

        private void addQuickLink(JPanel panel,String label,Path target){
            JButton link=button(label);link.setHorizontalAlignment(SwingConstants.LEFT);link.setMaximumSize(new Dimension(Integer.MAX_VALUE,34));
            link.addActionListener(e->{try{if(target.startsWith(HOME)||target.startsWith(APPS))Files.createDirectories(target);}catch(Exception ignored){}navigate(target);});
            panel.add(link);
        }
        private long countCategory(String label){
            String pattern=switch(label){case "Images"->"(?i).*\\.(png|jpg|jpeg|gif|bmp|webp|svg)$";case "Musique"->"(?i).*\\.(mp3|wav|flac|ogg|m4a|aac)$";case "Vidéos"->"(?i).*\\.(mp4|mkv|webm|avi|mov|mpeg|mpg)$";case "Documents"->"(?i).*\\.(pdf|txt|md|doc|docx|odt|rtf|csv|xls|xlsx|ppt|pptx)$";default->"(?i).*\\.mdc$";};
            Path base=label.equals("Applications .MDC")?APPS:HOME; if(!Files.isDirectory(base))return 0;
            try(java.util.stream.Stream<Path> stream=Files.walk(base,4)){return stream.filter(GeniOSDesktop.this::isUserVisibleEntry).filter(Files::isRegularFile).filter(p->p.getFileName().toString().matches(pattern)).limit(10001).count();}
            catch(Exception ex){return 0;}
        }
        private ListCellRenderer<? super Path> iconRenderer(){
            return new DefaultListCellRenderer(){public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean s,boolean f){
                super.getListCellRendererComponent(l,v,i,s,f);Path p=(Path)v;
                String badge=folderBadge(p);
                setText("<html><div style='text-align:center;width:112px'>"+(badge.isEmpty()?"":badge+"<br>")
                        +p.getFileName()+"</div></html>");
                setIcon(loadFileIcon(p,44));
                setHorizontalAlignment(SwingConstants.CENTER);setVerticalAlignment(SwingConstants.CENTER);
                setBackground(s?new Color(2,132,199,120):PANEL);setForeground(TEXT);
                setBorder(new CompoundBorder(new LineBorder(s?CYAN:new Color(56,189,248,35),1,true),new EmptyBorder(8,5,8,5)));return this;
            }};
        }
        private String folderBadge(Path path){
            if(!Files.isDirectory(path))return "";
            String name=path.getFileName().toString().toLowerCase(Locale.ROOT);
            if(name.equals("android"))return "⚙";
            if(name.equals("dcim")||name.equals("camera")||name.equals("pictures"))return "📷";
            if(name.equals("download")||name.equals("downloads"))return "⬇";
            if(name.equals("backups")||name.equals("backup"))return "▣";
            return "";
        }
        private ListCellRenderer<? super Path> listRenderer(){
            return new DefaultListCellRenderer(){public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean s,boolean f){
                super.getListCellRendererComponent(l,v,i,s,f);Path p=(Path)v;
                setText(p.getFileName()+(Files.isDirectory(p)?"/":""));
                setIcon(loadFileIcon(p,22));
                setBackground(s?new Color(2,132,199,120):PANEL);setForeground(TEXT);setBorder(new EmptyBorder(5,8,5,8));return this;
            }};
        }
        private void showCreateMenu(Component anchor){
            JPopupMenu menu=new JPopupMenu();
            JMenuItem folder=new JMenuItem("Nouveau dossier");folder.addActionListener(e->createEntry(true));
            JMenuItem file=new JMenuItem("Nouveau fichier");file.addActionListener(e->createEntry(false));
            JMenuItem shortcut=new JMenuItem("Nouveau raccourci");shortcut.addActionListener(e->{String name=JOptionPane.showInputDialog(this,"Nom du raccourci :");if(name!=null&&!name.isBlank())try{Path target=current.resolve(name+".desktop");Files.writeString(target,"[Desktop Entry]\\nType=Link\\nName="+name+"\\n");refresh();}catch(Exception ex){error(ex);}});
            menu.add(folder);menu.add(file);menu.add(shortcut);menu.show(anchor,0,anchor.getHeight());
        }
        private void bindListShortcut(String stroke,String name,Runnable action){
            KeyStroke key=KeyStroke.getKeyStroke(stroke);
            if(key==null){System.err.println("[GENIOS_SHORTCUTS] Raccourci explorateur ignoré : "+stroke);return;}
            // Ancestor bindings make file commands available throughout the Explorer window,
            // while a focused text field keeps its native editing shortcuts (Ctrl+C/V/A).
            InputMap input=getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
            input.put(key,name);
            getActionMap().put(name,new AbstractAction(){public void actionPerformed(ActionEvent e){action.run();}});
        }
        private void navigate(Path p){
            if(p==null)return;
            try{
                Path q=p.toRealPath();
                if(!safePath(q)||!Files.isDirectory(q)){status.setText("Dossier inaccessible");return;}
                if(current!=null&&!current.equals(q)&&!historyNavigation){backHistory.push(current);forwardHistory.clear();}
                current=q;location.setText(q.toString());updateBreadcrumbs();refresh();
                boolean homePage=q.equals(HOME);
                for(JButton action:folderActionButtons)action.setVisible(!homePage);
                homeRefreshButton.setVisible(homePage);
                centerLayout.show(centerCards,homePage?"home":"files");
            }catch(Exception ex){status.setText(ex.getMessage());}
        }
        private void navigateHistory(boolean forward){
            Deque<Path> source=forward?forwardHistory:backHistory;
            Deque<Path> destination=forward?backHistory:forwardHistory;
            if(source.isEmpty())return;
            Path target=source.pop();
            if(current!=null)destination.push(current);
            historyNavigation=true;
            try{navigate(target);}finally{historyNavigation=false;}
        }
        private void updateBreadcrumbs(){
            breadcrumbBar.removeAll();
            Path base=HOME;
            if(current.startsWith(APPS))base=APPS;
            else if(!current.startsWith(HOME)){
                for(Path volume:mountedExternalRoots())if(current.startsWith(volume)){base=volume;break;}
            }
            final Path breadcrumbRoot=base;
            Path cursor=breadcrumbRoot;
            JButton rootButton=button(breadcrumbRoot.equals(HOME)?"⌂ Interne":breadcrumbRoot.getFileName().toString());
            rootButton.setMargin(new Insets(2,5,2,5));
            rootButton.addActionListener(e->navigate(breadcrumbRoot));
            breadcrumbBar.add(rootButton);
            Path relative=breadcrumbRoot.relativize(current);
            for(Path part:relative){
                cursor=cursor.resolve(part);
                Path destination=cursor;
                JButton crumb=button(part.toString());
                crumb.setMargin(new Insets(2,5,2,5));
                crumb.addActionListener(e->navigate(destination));
                breadcrumbBar.add(new JLabel("›"));breadcrumbBar.add(crumb);
            }
            breadcrumbBar.revalidate();breadcrumbBar.repaint();
        }
        private void refresh(){
            allEntries.clear();
            try(DirectoryStream<Path> ds=Files.newDirectoryStream(current)){
                for(Path p:ds)if(!isSystemEntryName(p.getFileName().toString())
                        &&(showHiddenEntries||isUserVisibleEntry(p)))allEntries.add(p);
                applyCategory();
            }catch(Exception ex){status.setText("Erreur : "+ex.getMessage());}
        }
        private void applyCategory(){
            model.clear();String c=(String)category.getSelectedItem();
            List<Path> filtered=new ArrayList<>();
            for(Path p:allEntries)if(matchesCategory(p,c)&&(searchQuery.isEmpty()
                    ||p.getFileName().toString().toLowerCase(Locale.ROOT).contains(searchQuery)))filtered.add(p);
            Comparator<Path> comparator=switch(sortMode){
                case "Taille" -> Comparator.<Path>comparingLong(p->{try{return Files.isDirectory(p)?0L:Files.size(p);}catch(IOException ex){return 0L;}});
                case "Date" -> Comparator.<Path>comparingLong(p->{try{return Files.getLastModifiedTime(p).toMillis();}catch(IOException ex){return 0L;}}).reversed();
                case "Type" -> Comparator.<Path,String>comparing(p->{String n=p.getFileName().toString();int dot=n.lastIndexOf('.');return Files.isDirectory(p)?"":dot<0?"":n.substring(dot+1).toLowerCase(Locale.ROOT);});
                default -> Comparator.<Path,String>comparing(p->p.getFileName().toString().toLowerCase(Locale.ROOT));
            };
            filtered.sort(Comparator.comparing((Path p)->!Files.isDirectory(p)).thenComparing(comparator));
            for(Path p:filtered)model.addElement(p);
            status.setText(model.size()+" élément(s) — "+current+"  |  "+storageSummary(current));
        }
        private boolean matchesCategory(Path p,String c){if(c==null||c.equals("Tous les fichiers"))return true;if(c.equals("Dossiers"))return Files.isDirectory(p);if(Files.isDirectory(p))return false;String n=p.getFileName().toString().toLowerCase(Locale.ROOT);if(c.equals("Documents"))return n.matches(".*\\.(pdf|txt|md|doc|docx|odt|rtf|csv|xls|xlsx|ppt|pptx)$");if(c.equals("Images"))return n.matches(".*\\.(png|jpg|jpeg|gif|bmp|webp|svg)$");if(c.equals("Audio"))return n.matches(".*\\.(mp3|wav|flac|ogg|m4a|aac|aiff|au)$");if(c.equals("Vidéos"))return n.matches(".*\\.(mp4|mkv|webm|avi|mov|mpeg|mpg)$");if(c.equals("Applications .MDC"))return n.endsWith(".mdc");return !n.matches(".*\\.(pdf|txt|md|doc|docx|odt|rtf|csv|xls|xlsx|ppt|pptx|png|jpg|jpeg|gif|bmp|webp|svg|mp3|wav|flac|ogg|m4a|aac|aiff|au|mp4|mkv|webm|avi|mov|mpeg|mpg|mdc)$");}
        private Path selected(){return list.getSelectedValue();}
        private void createEntry(boolean dir){String name=JOptionPane.showInputDialog(this,dir?"Nom du dossier :":"Nom du fichier :");if(name==null||name.isBlank())return;try{Path target=current.resolve(name).normalize();if(!target.getParent().equals(current))throw new IOException("Nom invalide");if(dir)Files.createDirectory(target);else Files.createFile(target);refresh();}catch(Exception ex){error(ex);}}
        private void renameSelected(){Path p=selected();if(p==null)return;String name=JOptionPane.showInputDialog(this,"Nouveau nom :",p.getFileName().toString());if(name==null||name.isBlank())return;try{if(name.contains("/")||name.indexOf((char)92)>=0||name.equals(".")||name.equals(".."))throw new IOException("Nom invalide");Path target=current.resolve(name).normalize();if(!target.getParent().equals(current))throw new IOException("Nom invalide");Files.move(p,target);refresh();}catch(Exception ex){error(ex);}}
        private void deleteSelected(){
            List<Path> chosen=list.getSelectedValuesList();if(chosen.isEmpty())return;
            boolean permanent=isInsideTrash(current);
            if(permanent && JOptionPane.showConfirmDialog(this,
                    "Supprimer définitivement "+chosen.size()+" élément(s) ?",
                    "Suppression définitive",JOptionPane.YES_NO_OPTION,JOptionPane.WARNING_MESSAGE)!=JOptionPane.YES_OPTION)return;
            try{
                for(Path p:chosen){if(permanent)deleteTree(p);else moveToTrash(p);}
                refresh();
            }catch(Exception ex){error(ex);}
        }
        private void deletePermanentlySelected(){
            List<Path> chosen=list.getSelectedValuesList();if(chosen.isEmpty())return;
            if(JOptionPane.showConfirmDialog(this,"Supprimer définitivement "+chosen.size()+" élément(s) ?",
                    "Suppression définitive",JOptionPane.YES_NO_OPTION,JOptionPane.WARNING_MESSAGE)!=JOptionPane.YES_OPTION)return;
            try{for(Path p:chosen)deleteTree(p);refresh();}catch(Exception ex){error(ex);}
        }
        private void restoreSelected(){
            List<Path> chosen=list.getSelectedValuesList();if(chosen.isEmpty())return;
            try{for(Path p:chosen)restoreFromTrash(p);refresh();}catch(Exception ex){error(ex);}
        }
        private void showProperties(){
            Path p=selected();if(p==null)return;
            try{
                BasicFileAttributes a=Files.readAttributes(p,BasicFileAttributes.class);
                String type=Files.isDirectory(p)?"Dossier":"Fichier";
                String size=Files.isDirectory(p)?"—":formatSize(a.size());
                String permissions="Indisponibles";
                try{permissions=Files.getPosixFilePermissions(p).toString();}
                catch(UnsupportedOperationException ignored){}
                String details="Nom : "+p.getFileName()+"\\nType : "+type+"\\nTaille : "+size
                        +"\\nModifié : "+a.lastModifiedTime()+"\\nPermissions : "+permissions
                        +"\\nEmplacement : "+p;
                JOptionPane.showMessageDialog(this,details,"Propriétés",JOptionPane.INFORMATION_MESSAGE);
            }catch(Exception ex){error(ex);}
        }
        private void movePath(Path source,Path target)throws IOException{
            try{Files.move(source,target);}
            catch(IOException moveError){
                if(Files.exists(target,LinkOption.NOFOLLOW_LINKS))throw moveError;
                try{
                    copyTree(source,target);
                    deleteTree(source);
                }catch(IOException copyError){
                    try{deleteTree(target);}catch(IOException cleanup){copyError.addSuppressed(cleanup);}
                    copyError.addSuppressed(moveError);
                    throw copyError;
                }
            }
        }
        private void paste(){
            if(clipboardPaths.isEmpty())return;
            try{
                Path destination=current.toRealPath();
                if(!safePath(destination))throw new IOException("Destination non autorisée.");
                for(Path original:clipboardPaths){                    if(!Files.exists(original,LinkOption.NOFOLLOW_LINKS))continue;
                    Path source=original.toRealPath();
                    if(!safePath(source))throw new IOException("Copie refusée : un élément pointe hors des dossiers autorisés.");
                    Path target=destination.resolve(source.getFileName()).normalize();
                    if(!target.getParent().equals(destination))throw new IOException("Destination invalide.");
                    if(Files.exists(target,LinkOption.NOFOLLOW_LINKS))throw new IOException("Un élément existe déjà : "+target.getFileName());
                    if(source.equals(target))continue;
                    if(clipboardCut)movePath(source,target);else copyTree(source,target);
                }
                clipboardPaths.clear();refresh();
            }catch(Exception ex){error(ex);}
        }
        private void openSelected(){Path p=selected();if(p==null)return;if(Files.isDirectory(p)){navigate(p);return;}openFile(p);}
        private void showExplorerMenu(Component anchor){
            JPopupMenu menu=new JPopupMenu();
            JMenuItem refreshItem=new JMenuItem("Actualiser");refreshItem.addActionListener(e->refresh());menu.add(refreshItem);
            JMenu sort=new JMenu("Trier par");
            for(String key:List.of("Nom","Taille","Date","Type")){
                JMenuItem item=new JMenuItem(key);item.addActionListener(e->{sortMode=key;applyCategory();});sort.add(item);
            }
            menu.add(sort);
            JMenu display=new JMenu("Affichage");
            for(String label:List.of("Icônes","Liste","Détails")){
                JMenuItem item=new JMenuItem(label);item.addActionListener(e->view.setSelectedItem(label));display.add(item);
            }
            menu.add(display);
            JCheckBoxMenuItem hidden=new JCheckBoxMenuItem("Afficher les fichiers cachés",showHiddenEntries);
            hidden.addActionListener(e->{showHiddenEntries=hidden.isSelected();refresh();});menu.add(hidden);
            JMenuItem addBookmark=new JMenuItem("Ajouter le dossier aux favoris");
            addBookmark.addActionListener(e->addBookmark(current));menu.add(addBookmark);
            menu.show(anchor,0,anchor.getHeight());
        }

        private void context(int x,int y){
            int row=list.locationToIndex(new Point(x,y));
            boolean onItem=row>=0&&list.getCellBounds(row,row)!=null&&list.getCellBounds(row,row).contains(x,y);
            if(onItem&&!list.isSelectedIndex(row))list.setSelectedIndex(row);
            else if(!onItem)list.clearSelection();
            boolean hasSelection=!list.isSelectionEmpty();
            JPopupMenu m=new JPopupMenu();

            JMenuItem newFolder=new JMenuItem("Nouveau dossier");
            newFolder.addActionListener(e->createEntry(true));
            JMenuItem newFile=new JMenuItem("Nouveau fichier texte");
            newFile.addActionListener(e->createEntry(false));
            m.add(newFolder);m.add(newFile);m.addSeparator();

            JMenu sort=new JMenu("Trier par");
            for(String key:List.of("Nom","Taille","Date","Type")){
                JMenuItem item=new JMenuItem(key);
                item.addActionListener(e->{sortMode=key;applyCategory();});
                sort.add(item);
            }
            JMenu display=new JMenu("Affichage");
            for(String label:List.of("Icônes","Liste","Détails")){
                JMenuItem item=new JMenuItem(label);
                item.addActionListener(e->{
                    if("Détails".equals(label)){view.setSelectedItem("Détails");list.setLayoutOrientation(JList.VERTICAL);list.setVisibleRowCount(-1);list.setFixedCellWidth(-1);list.setFixedCellHeight(42);list.setCellRenderer(detailsRenderer());}
                    else view.setSelectedItem(label);
                });
                display.add(item);
            }
            m.add(sort);m.add(display);
            JCheckBoxMenuItem hidden=new JCheckBoxMenuItem("Afficher les fichiers cachés",showHiddenEntries);
            hidden.addActionListener(e->{showHiddenEntries=hidden.isSelected();refresh();});
            m.add(hidden);
            JMenuItem refreshItem=new JMenuItem("Actualiser");
            refreshItem.addActionListener(e->refresh());m.add(refreshItem);
            JMenuItem parent=new JMenuItem("Dossier parent");
            parent.addActionListener(e->navigate(current.getParent()));m.add(parent);
            m.addSeparator();

            JMenuItem open=new JMenuItem("Ouvrir");
            open.setEnabled(hasSelection);open.addActionListener(e->openSelected());m.add(open);
            JMenuItem openWith=new JMenuItem("Ouvrir avec…");
            openWith.setEnabled(hasSelection&&list.getSelectedValuesList().size()==1&&!Files.isDirectory(selected()));
            openWith.addActionListener(e->openWithSelected());m.add(openWith);
            for(String action:List.of("Copier","Couper","Coller","Copier vers…","Déplacer vers…","Renommer",
                    "Compresser en ZIP","Extraire ici","Partager / Envoyer vers","Ajouter aux favoris","Propriétés",
                    isInsideTrash(current)?"Supprimer définitivement":"Mettre à la corbeille")){
                JMenuItem item=new JMenuItem(action);
                boolean needsSelection=!Set.of("Coller").contains(action);
                item.setEnabled((!needsSelection||hasSelection)
                        &&(!"Coller".equals(action)||!clipboardPaths.isEmpty())
                        &&(!"Extraire ici".equals(action)||hasSelection&&list.getSelectedValuesList().size()==1
                            &&selected().getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")));
                item.addActionListener(e->{
                    switch(action){
                        case "Copier":clipboardPaths=new ArrayList<>(list.getSelectedValuesList());clipboardCut=false;break;
                        case "Couper":clipboardPaths=new ArrayList<>(list.getSelectedValuesList());clipboardCut=true;break;
                        case "Coller":paste();break;
                        case "Copier vers…":chooseDestination(false);break;
                        case "Déplacer vers…":chooseDestination(true);break;
                        case "Renommer":renameSelected();break;
                        case "Compresser en ZIP":compressSelected();break;
                        case "Extraire ici":extractSelected();break;
                        case "Partager / Envoyer vers":chooseDestination(false);break;
                        case "Ajouter aux favoris":addBookmark(selected());break;
                        case "Propriétés":showProperties();break;
                        case "Supprimer définitivement":deletePermanentlySelected();break;
                        case "Mettre à la corbeille":deleteSelected();break;
                    }
                });
                m.add(item);
            }
            if(isInsideTrash(current)){
                m.addSeparator();
                JMenuItem restore=new JMenuItem("Restaurer");
                restore.setEnabled(hasSelection);restore.addActionListener(e->restoreSelected());m.add(restore);
                JMenuItem empty=new JMenuItem("Vider la corbeille");
                empty.addActionListener(e->{emptyTrash();refresh();});m.add(empty);
            }
            m.show(list,x,y);
        }

        private Path bookmarkFile(){
            return HOME.resolve(".config/genios/explorer-bookmarks.txt");
        }
        private List<Path> loadBookmarks(){
            List<Path> result=new ArrayList<>();
            Path file=bookmarkFile();
            if(!Files.isRegularFile(file))return result;
            try{
                for(String line:Files.readAllLines(file,StandardCharsets.UTF_8)){
                    if(line.isBlank())continue;
                    Path path=Paths.get(line).toAbsolutePath().normalize();
                    if(safePath(path)&&Files.isDirectory(path)&&!result.contains(path))result.add(path);
                }
            }catch(Exception ignored){}
            return result;
        }
        private void addBookmark(Path path){
            if(path==null||!Files.isDirectory(path))return;
            try{
                Path file=bookmarkFile();Files.createDirectories(file.getParent());
                List<String> lines=new ArrayList<>();
                if(Files.isRegularFile(file))lines.addAll(Files.readAllLines(file,StandardCharsets.UTF_8));
                String value=path.toAbsolutePath().normalize().toString();
                if(!lines.contains(value))lines.add(value);
                Files.write(file,lines,StandardCharsets.UTF_8,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING);
                status.setText("Ajouté aux favoris : "+path.getFileName()+" (visible à la prochaine ouverture de l’accueil)");
            }catch(Exception ex){error(ex);}
        }

        private ListCellRenderer<? super Path> detailsRenderer(){
            return new DefaultListCellRenderer(){
                @Override public Component getListCellRendererComponent(JList<?> owner,Object value,int index,boolean selected,boolean focus){
                    super.getListCellRendererComponent(owner,value,index,selected,focus);
                    Path path=(Path)value;
                    String size=Files.isDirectory(path)?"Dossier":formatSize(fileSize(path));
                    String modified="";
                    try{modified=java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                            .withZone(java.time.ZoneId.systemDefault()).format(Files.getLastModifiedTime(path).toInstant());}
                    catch(Exception ignored){}
                    setText(path.getFileName()+"     "+size+"     "+modified);
                    setIcon(loadFileIcon(path,22));
                    setBackground(selected?new Color(2,132,199,120):PANEL);setForeground(TEXT);
                    setBorder(new EmptyBorder(5,8,5,8));return this;
                }
            };
        }
        private long fileSize(Path path){try{return Files.isDirectory(path)?0L:Files.size(path);}catch(IOException ex){return 0L;}}
        private void openSendFiles(){
            JFileChooser sourceChooser=new JFileChooser(HOME.toFile());
            sourceChooser.setDialogTitle("Sélectionner les fichiers à envoyer");
            sourceChooser.setMultiSelectionEnabled(true);
            sourceChooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
            if(sourceChooser.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;
            File[] selectedFiles=sourceChooser.getSelectedFiles();
            if(selectedFiles.length==0&&sourceChooser.getSelectedFile()!=null)
                selectedFiles=new File[]{sourceChooser.getSelectedFile()};
            if(selectedFiles.length==0)return;
            JFileChooser destinationChooser=new JFileChooser(HOME.toFile());
            destinationChooser.setDialogTitle("Choisir le dossier de destination (clé USB, carte SD ou partage réseau monté)");
            destinationChooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            destinationChooser.setAcceptAllFileFilterUsed(false);
            if(destinationChooser.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;
            try{
                Path destination=destinationChooser.getSelectedFile().toPath().toRealPath();
                if(!safePath(destination))throw new IOException("Destination non autorisée.");
                for(File file:selectedFiles){
                    Path source=file.toPath().toRealPath();
                    if(!safePath(source)||destination.startsWith(source))throw new IOException("Source ou destination non autorisée.");
                    Path target=destination.resolve(source.getFileName());
                    if(Files.exists(target,LinkOption.NOFOLLOW_LINKS))throw new IOException("Un élément existe déjà : "+target.getFileName());
                    copyTree(source,target);
                }
                JOptionPane.showMessageDialog(this,selectedFiles.length+" élément(s) envoyé(s) vers "+destination,
                        "Send Files",JOptionPane.INFORMATION_MESSAGE);
                refresh();
            }catch(Exception ex){error(ex);}
        }

        private void openWithSelected(){
            Path source=selected();if(source==null)return;
            JFileChooser chooser=new JFileChooser();
            chooser.setDialogTitle("Choisir une application pour ouvrir "+source.getFileName());
            chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
            if(chooser.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;
            try{new ProcessBuilder(chooser.getSelectedFile().getAbsolutePath(),source.toString()).start();}
            catch(Exception ex){error(ex);}
        }
        private void chooseDestination(boolean move){
            List<Path> chosen=new ArrayList<>(list.getSelectedValuesList());if(chosen.isEmpty())return;
            JFileChooser chooser=new JFileChooser(current.toFile());
            chooser.setDialogTitle(move?"Déplacer vers…":"Copier vers…");
            chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            chooser.setAcceptAllFileFilterUsed(false);
            if(chooser.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;
            try{
                Path destination=chooser.getSelectedFile().toPath().toRealPath();
                if(!safePath(destination))throw new IOException("Destination non autorisée.");
                for(Path sourcePath:chosen){
                    Path source=sourcePath.toRealPath();
                    if(!safePath(source)||source.equals(destination)||destination.startsWith(source))
                        throw new IOException("Déplacement/copie non autorisé.");
                    Path target=destination.resolve(source.getFileName());
                    if(Files.exists(target,LinkOption.NOFOLLOW_LINKS))throw new IOException("Un élément porte déjà ce nom : "+target.getFileName());
                    if(move)movePath(source,target);else copyTree(source,target);
                }
                refresh();
            }catch(Exception ex){error(ex);}
        }
        private void compressSelected(){
            List<Path> chosen=new ArrayList<>(list.getSelectedValuesList());if(chosen.isEmpty())return;
            String suggested=chosen.size()==1?chosen.get(0).getFileName().toString()+".zip":"Archive.zip";
            String name=JOptionPane.showInputDialog(this,"Nom de l’archive ZIP :",suggested);
            if(name==null||name.isBlank())return;
            if(!name.toLowerCase(Locale.ROOT).endsWith(".zip"))name+=".zip";
            Path archive=current.resolve(name).normalize();
            if(!archive.getParent().equals(current)||Files.exists(archive)){error(new IOException("Nom invalide ou archive déjà existante."));return;}
            try(java.util.zip.ZipOutputStream zip=new java.util.zip.ZipOutputStream(Files.newOutputStream(archive))){
                for(Path source:chosen){
                    Path safe=source.toRealPath();if(!safePath(safe))throw new IOException("Source non autorisée.");
                    if(Files.isDirectory(safe)){
                        Files.walkFileTree(safe,new SimpleFileVisitor<>(){
                            @Override public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes attrs)throws IOException{
                                String entry=safe.getFileName()+"/"+safe.relativize(dir).toString().replace(java.io.File.separatorChar,'/');
                                if(!entry.endsWith("/"))entry+="/";zip.putNextEntry(new java.util.zip.ZipEntry(entry));zip.closeEntry();return FileVisitResult.CONTINUE;
                            }
                            @Override public FileVisitResult visitFile(Path file,BasicFileAttributes attrs)throws IOException{
                                String entry=safe.getFileName()+"/"+safe.relativize(file).toString().replace(java.io.File.separatorChar,'/');
                                zip.putNextEntry(new java.util.zip.ZipEntry(entry));Files.copy(file,zip);zip.closeEntry();return FileVisitResult.CONTINUE;
                            }
                        });
                    }else{zip.putNextEntry(new java.util.zip.ZipEntry(safe.getFileName().toString()));Files.copy(safe,zip);zip.closeEntry();}
                }
                refresh();
            }catch(Exception ex){try{Files.deleteIfExists(archive);}catch(IOException ignored){}error(ex);}
        }
        private void extractSelected(){
            Path archive=selected();if(archive==null)return;
            Path destination=current.resolve(archive.getFileName().toString().replaceFirst("(?i)\\.zip$","")).normalize();
            if(!destination.getParent().equals(current)||Files.exists(destination)){error(new IOException("Le dossier d’extraction existe déjà."));return;}
            try{
                Files.createDirectory(destination);
                try(java.util.zip.ZipInputStream zip=new java.util.zip.ZipInputStream(Files.newInputStream(archive))){
                    java.util.zip.ZipEntry entry;
                    while((entry=zip.getNextEntry())!=null){
                        Path output=destination.resolve(entry.getName()).normalize();
                        if(!output.startsWith(destination))throw new IOException("Archive invalide : chemin interdit.");
                        if(entry.isDirectory())Files.createDirectories(output);
                        else{Files.createDirectories(output.getParent());try(OutputStream out=Files.newOutputStream(output)){zip.transferTo(out);}}
                        zip.closeEntry();
                    }
                }
                refresh();
            }catch(Exception ex){try{deleteTree(destination);}catch(IOException ignored){}error(ex);}
        }

    }

    private boolean isUserVisibleEntry(Path path){
        String name=path.getFileName()==null?"":path.getFileName().toString();
        if(name.startsWith("."))return false;
        return !isSystemEntryName(name);
    }
    private boolean isSystemEntryName(String name){
        return Set.of("lost+found","System Volume Information","$RECYCLE.BIN","Recovery",
                "Windows","Program Files","ProgramData","proc","sys","dev","boot","etc","usr","var","bin","sbin").contains(name);
    }

    private String storageSummary(Path path){
        try{
            FileStore store=Files.getFileStore(path);
            return "Libre : "+formatSize(store.getUsableSpace())+" / "+formatSize(store.getTotalSpace());
        }catch(Exception ex){return "Espace mémoire indisponible";}
    }

    private List<Path> mountedExternalRoots(){
        List<Path> roots=new ArrayList<>();
        Set<String> seenStores=new HashSet<>();
        Path mounts=Paths.get("/proc/mounts");
        try{
            FileStore internal=Files.getFileStore(HOME);
            for(String line:Files.readAllLines(mounts,StandardCharsets.UTF_8)){
                String[] fields=line.split("\\s+");
                if(fields.length<3)continue;
                String point=fields[1].replace("\\040"," ").replace("\\011","\\t");
                boolean candidate=point.startsWith("/mnt/")||point.startsWith("/media/")
                        ||point.startsWith("/run/media/");
                if(!candidate)continue;
                Path mount=Paths.get(point).normalize();
                if(!Files.isDirectory(mount)||mount.getNameCount()<2)continue;
                try{
                    FileStore store=Files.getFileStore(mount);
                    if(store.equals(internal))continue;
                    String identity=store.name()+"|"+store.type()+"|"+store.getTotalSpace();
                    if(seenStores.add(identity))roots.add(mount);
                }catch(Exception ignored){}
            }
        }catch(Exception ignored){}
        roots.sort(Comparator.comparing(Path::toString));
        return roots;
    }

    private void showExternalVolumes(Component anchor, java.util.function.Consumer<Path> navigator){
        JPopupMenu menu=new JPopupMenu();
        List<Path> volumes=mountedExternalRoots();
        if(volumes.isEmpty()){
            JMenuItem empty=new JMenuItem("Aucun stockage externe détecté");
            empty.setEnabled(false);menu.add(empty);
        }else{
            for(Path volume:volumes){
                JMenuItem item=new JMenuItem(volume.getFileName()+" — "+storageSummary(volume));
                item.addActionListener(e->navigator.accept(volume));menu.add(item);
            }
        }
        menu.show(anchor,0,anchor.getHeight());
    }

    private void openFile(Path p) {
        try { p=p.toRealPath(); if(!safePath(p)) throw new IOException("Accès refusé hors des dossiers utilisateur."); } catch(IOException ex) { error(ex); return; }
        String name=p.getFileName().toString().toLowerCase(Locale.ROOT);
        try {
            if(name.endsWith(".mdc")) { launchMdc(p); return; }
            if(name.matches(".*\\.(txt|md|json|xml|html|htm|css|js|java|py|sh|log|ini|cfg|csv|yml|yaml)$")) {
                String content=Files.readString(p,StandardCharsets.UTF_8);
                JInternalFrame w=createWindow("text:"+p,"Éditeur — "+p.getFileName(),760,520);
                JTextArea area=new JTextArea(content);area.setBackground(PANEL);area.setForeground(TEXT);area.setCaretColor(CYAN);area.setFont(new Font(Font.MONOSPACED,Font.PLAIN,13));area.setLineWrap(false);
                w.add(new JScrollPane(area)); return;
            }
            if(name.endsWith(".pdf")) { openPdf(p); return; }
            if(isMediaFile(p,name)) { openMedia(p); return; }
            if(name.matches(".*\\.(png|jpg|jpeg|gif|bmp|webp)$")) {
                JInternalFrame w=createWindow("image:"+p,"Image — "+p.getFileName(),700,500);
                JLabel img=new JLabel(new ImageIcon(new ImageIcon(p.toString()).getImage().getScaledInstance(640,420,Image.SCALE_SMOOTH)));
                img.setHorizontalAlignment(SwingConstants.CENTER);w.add(new JScrollPane(img));return;
            }
            openWithDesktop(p);
        } catch(Exception ex){error(ex);}
    }

    private boolean isMediaFile(Path file,String name) {
        String mime;
        try { mime=Files.probeContentType(file); } catch(Exception ignored) { mime=null; }
        if(mime!=null&&(mime.startsWith("audio/")||mime.startsWith("video/"))) return true;
        return name.matches(".*\\.(mp3|mp2|mp1|wav|wave|flac|ogg|oga|opus|m4a|m4b|m4p|aac|ac3|eac3|dts|aiff|aif|au|mid|midi|wma|amr|ape|wv|mpc|tta|mp4|m4v|mkv|webm|avi|mov|qt|wmv|flv|f4v|mpeg|mpg|mpe|m2v|m4v|3gp|3g2|ts|m2ts|mts|vob|ogv|divx|asf|rm|rmvb|dv|y4m)$");
    }

    private void openMedia(Path file) throws Exception {
        List<String[]> readers=new ArrayList<>();
        addReaderIfAvailable(readers,"MPV","mpv"); addReaderIfAvailable(readers,"VLC","vlc");
        addReaderIfAvailable(readers,"FFplay","ffplay"); addReaderIfAvailable(readers,"Parole","parole");
        if(readers.isEmpty()){openWithDesktop(file);return;}
        Path associations=ROOT.resolve("Settings/file-associations.properties"); Properties saved=new Properties();
        try{if(Files.isRegularFile(associations))try(InputStream in=Files.newInputStream(associations)){saved.load(in);}}catch(Exception ignored){}
        String ext=fileExtension(file);String preferred=saved.getProperty(ext,"");String[] selected=null;
        for(String[] reader:readers)if(reader[1].equals(preferred)){selected=reader;break;}
        boolean remember=false;
        if(selected==null&&readers.size()==1)selected=readers.get(0);
        if(selected==null){
            JComboBox<String> choices=new JComboBox<>();for(String[] reader:readers)choices.addItem(reader[0]);
            JCheckBox always=new JCheckBox("Toujours utiliser cette application pour ."+ext);
            JPanel panel=new JPanel(new BorderLayout(8,8));panel.add(new JLabel("Choisissez le lecteur pour : "+file.getFileName()),BorderLayout.NORTH);
            panel.add(choices,BorderLayout.CENTER);panel.add(always,BorderLayout.SOUTH);
            if(JOptionPane.showConfirmDialog(frame,panel,"Ouvrir avec…",JOptionPane.OK_CANCEL_OPTION,JOptionPane.QUESTION_MESSAGE)!=JOptionPane.OK_OPTION)return;
            selected=readers.get(choices.getSelectedIndex());remember=always.isSelected();
        }
        if(remember){saved.setProperty(ext,selected[1]);Files.createDirectories(associations.getParent());try(OutputStream out=Files.newOutputStream(associations)){saved.store(out,"GeniOS file associations");}}
        List<String> command=new ArrayList<>();
        switch(selected[1]){
            case "mpv" -> command.addAll(List.of("mpv","--no-config","--hwdec=no","--force-window=yes","--keep-open=yes","--",file.toAbsolutePath().toString()));
            case "vlc" -> command.addAll(List.of("vlc","--started-from-file",file.toAbsolutePath().toString()));
            case "ffplay" -> command.addAll(List.of("ffplay","-autoexit",file.toAbsolutePath().toString()));
            default -> command.addAll(List.of("parole",file.toAbsolutePath().toString()));
        }
        Path log=ROOT.resolve("Cache/media-player.log");Files.createDirectories(log.getParent());
        new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile())).start();
    }
    private void addReaderIfAvailable(List<String[]> readers,String label,String executable){
        try{Process p=new ProcessBuilder("sh","-c","command -v "+executable).start();
            if(p.waitFor(900,java.util.concurrent.TimeUnit.MILLISECONDS)&&p.exitValue()==0)readers.add(new String[]{label,executable});else p.destroyForcibly();
        }catch(Exception ignored){}
    }
    private String fileExtension(Path file){String n=file.getFileName().toString();int dot=n.lastIndexOf('.');return dot<0?"file":n.substring(dot+1).toLowerCase(Locale.ROOT);}
    private void openWithDesktop(Path file)throws IOException{
        try{new ProcessBuilder("xdg-open",file.toAbsolutePath().toString()).start();}
        catch(IOException ex){if(Desktop.isDesktopSupported())Desktop.getDesktop().open(file.toFile());else throw new IOException("Aucune application n'est associée à ce type de fichier.",ex);}
    }

    private void openAudio(Path file) throws Exception {
        Clip clip = AudioSystem.getClip();
        clip.open(AudioSystem.getAudioInputStream(file.toFile()));
        JInternalFrame w=createWindow("audio:"+file,"Lecteur audio — "+file.getFileName(),430,180);
        JPanel p=appPanel(); JLabel title=new JLabel(file.getFileName().toString());title.setForeground(CYAN);
        JLabel state=new JLabel("Prêt");state.setForeground(TEXT);
        JButton play=button("▶ Lecture / Pause"), stop=button("■ Arrêter");
        JPanel controls=new JPanel(new FlowLayout(FlowLayout.CENTER));controls.setOpaque(false);controls.add(play);controls.add(stop);
        p.add(title,BorderLayout.NORTH);p.add(state,BorderLayout.CENTER);p.add(controls,BorderLayout.SOUTH);w.add(p);
        play.addActionListener(e->{if(clip.isRunning()){clip.stop();state.setText("En pause");}else{clip.start();state.setText("Lecture");}});
        stop.addActionListener(e->{clip.stop();clip.setFramePosition(0);state.setText("Arrêté");});
        w.addInternalFrameListener(new InternalFrameAdapter(){@Override public void internalFrameClosed(InternalFrameEvent e){clip.stop();clip.close();}});
    }

    private void openPdf(Path file) throws Exception {
        JInternalFrame w=createWindow("pdf:"+file,"Visionneuse PDF — "+file.getFileName(),820,600);
        JPanel p=appPanel(); JLabel pageImage=new JLabel("Préparation du document…",SwingConstants.CENTER);
        pageImage.setForeground(TEXT);pageImage.setBackground(PANEL);pageImage.setOpaque(true);
        JLabel pageLabel=new JLabel();pageLabel.setForeground(TEXT);
        JButton previous=button("← Page précédente"), next=button("Page suivante →");
        JPanel controls=new JPanel(new FlowLayout(FlowLayout.CENTER));controls.setOpaque(false);controls.add(previous);controls.add(pageLabel);controls.add(next);
        p.add(controls,BorderLayout.NORTH);p.add(new JScrollPane(pageImage),BorderLayout.CENTER);w.add(p);
        Path cache=HOME.resolve(".cache/genios/pdf");Files.createDirectories(cache);
        String base="pdf-"+Integer.toHexString(file.toString().hashCode());
        int[] page={1};int[] pages={1};
        try {
            Process info=new ProcessBuilder("pdfinfo",file.toString()).redirectErrorStream(true).start();
            String output=new String(info.getInputStream().readAllBytes(),StandardCharsets.UTF_8);info.waitFor();
            java.util.regex.Matcher m=java.util.regex.Pattern.compile("Pages:\\s+(\\d+)").matcher(output);
            if(m.find())pages[0]=Math.max(1,Integer.parseInt(m.group(1)));
        } catch(Exception ignored) {}
        Runnable render=()->{
            try {
                Path prefix=cache.resolve(base+"-"+page[0]);
                Process convert=new ProcessBuilder("pdftoppm","-f",String.valueOf(page[0]),"-l",String.valueOf(page[0]),"-singlefile","-scale-to","1100","-png",file.toString(),prefix.toString()).redirectErrorStream(true).start();
                if(convert.waitFor()!=0)throw new IOException("Impossible de convertir cette page PDF.");
                Path png=Paths.get(prefix+".png");Image image=javax.imageio.ImageIO.read(png.toFile());
                if(image==null)throw new IOException("Page PDF illisible.");
                pageImage.setText("");pageImage.setIcon(new ImageIcon(image));pageLabel.setText(page[0]+" / "+pages[0]);
                previous.setEnabled(page[0]>1);next.setEnabled(page[0]<pages[0]);
            } catch(Exception ex){pageImage.setIcon(null);pageImage.setText("Erreur PDF : "+ex.getMessage());}
        };
        previous.addActionListener(e->{if(page[0]>1){page[0]--;render.run();}});
        next.addActionListener(e->{if(page[0]<pages[0]){page[0]++;render.run();}});
        render.run();
    }

    private void openMdcManager() {
        JInternalFrame w=createWindow("mdc","Applications .MDC",700,500);
        JPanel p=appPanel();DefaultListModel<Path> model=new DefaultListModel<>();JList<Path> apps=new JList<>(model);
        apps.setBackground(PANEL);apps.setForeground(TEXT);apps.setSelectionBackground(new Color(2,132,199,130));
        apps.setCellRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list,Object value,int index,boolean selected,boolean focus) {
                super.getListCellRendererComponent(list,value,index,selected,focus);
                if(value instanceof Path) {
                    Path packagePath=(Path)value;
                    setText(packagePath.getFileName().toString());
                    ImageIcon icon=loadMdcPackageIcon(packagePath,34);
                    if(icon==null) {
                        Path fallback=Paths.get("/usr/share/genios/icons/mdc.png");
                        if(Files.isRegularFile(fallback)) {
                            Image image=new ImageIcon(fallback.toString()).getImage().getScaledInstance(34,34,Image.SCALE_SMOOTH);
                            icon=new ImageIcon(image);
                        }
                    }
                    setIcon(icon); setIconTextGap(12); setBorder(new EmptyBorder(6,10,6,10));
                    setBackground(selected?new Color(2,132,199,130):PANEL); setForeground(TEXT);
                }
                return this;
            }
        });
        Runnable refresh=()->{model.clear();try(DirectoryStream<Path> ds=Files.newDirectoryStream(APPS,"*.MDC")){for(Path f:ds)model.addElement(f);}catch(IOException ignored){}};
        JButton install=button("Installer un .MDC"),run=button("Lancer"),remove=button("Désinstaller"),refreshBtn=button("Actualiser");
        JPanel actions=new JPanel(new FlowLayout(FlowLayout.LEFT));actions.setOpaque(false);for(JButton b:List.of(install,run,remove,refreshBtn))actions.add(b);
        p.add(actions,BorderLayout.NORTH);p.add(new JScrollPane(apps),BorderLayout.CENTER);
        install.addActionListener(e->{
            JFileChooser fc=new JFileChooser();
            fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Applications GeniOS (*.MDC)","MDC"));
            if(fc.showOpenDialog(w)==JFileChooser.APPROVE_OPTION){
                Path src=fc.getSelectedFile().toPath();
                new SwingWorker<Integer,Void>() {
                    protected Integer doInBackground() throws Exception {
                        return runMdcCommand("install",src.toAbsolutePath().toString());
                    }
                    protected void done() {
                        try { int code=get(); if(code==0) refresh.run(); else error(new IOException("Installation .MDC refusée. Consultez Cache/mdc-manager.log.")); }
                        catch(Exception ex){error(ex);}
                    }
                }.execute();
            }
        });
        run.addActionListener(e->{Path selected=apps.getSelectedValue();if(selected!=null)launchMdc(selected);});
        remove.addActionListener(e->{
            Path selected=apps.getSelectedValue();
            if(selected!=null&&JOptionPane.showConfirmDialog(w,"Désinstaller "+selected.getFileName()+" ?","Confirmation",JOptionPane.YES_NO_OPTION)==JOptionPane.YES_OPTION){
                new SwingWorker<Integer,Void>() {
                    protected Integer doInBackground() throws Exception { return runMdcCommand("uninstall",selected.getFileName().toString()); }
                    protected void done() {
                        try { int code=get(); if(code==0) refresh.run(); else error(new IOException("Désinstallation impossible. Consultez Cache/mdc-manager.log.")); }
                        catch(Exception ex){error(ex);}
                    }
                }.execute();
            }
        });
        refreshBtn.addActionListener(e->refresh.run());apps.addMouseListener(new MouseAdapter(){public void mouseClicked(MouseEvent e){if(e.getClickCount()==2&&apps.getSelectedValue()!=null)launchMdc(apps.getSelectedValue());}});
        refresh.run();w.add(p);
    }

    private int runMdcCommand(String... args) throws Exception {
        Files.createDirectories(ROOT.resolve("Cache"));
        List<String> command=new ArrayList<>();
        command.add("/usr/bin/python3");
        command.add("/usr/local/bin/genios_mdc.py");
        command.addAll(Arrays.asList(args));
        ProcessBuilder pb=new ProcessBuilder(command);
        pb.directory(ROOT.toFile());
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(ROOT.resolve("Cache/mdc-manager.log").toFile()));
        return pb.start().waitFor();
    }

    private void launchMdc(Path file) {
        try {
            ProcessBuilder pb=new ProcessBuilder("/usr/bin/python3","/usr/local/bin/genios_mdc.py","run",file.toAbsolutePath().toString());
            pb.directory(ROOT.toFile());pb.redirectErrorStream(true);pb.redirectOutput(ProcessBuilder.Redirect.appendTo(ROOT.resolve("Cache").resolve("mdc-"+System.currentTimeMillis()+".log").toFile()));pb.start();
        } catch(Exception ex){error(ex);}
    }

    private void openGamepadSettings() {
        JInternalFrame window=createWindow("gamepads","Manettes — configuration de jeu",820,590);
        JPanel root=appPanel();root.setLayout(new BorderLayout(12,12));
        JPanel header=settingsPage();
        header.add(info("MANETTES / GAME INPUT","Connectez une manette USB ou Bluetooth. GeniOS détecte les contrôleurs exposés par Linux."));
        header.add(info("Compatibilité","Manettes USB, Xbox, PlayStation et contrôleurs Bluetooth compatibles avec les pilotes Linux evdev/joystick. La compatibilité réelle dépend du pilote."));
        root.add(header,BorderLayout.NORTH);
        DefaultListModel<String> devicesModel=new DefaultListModel<>();
        JList<String> devices=new JList<>(devicesModel);devices.setBackground(PANEL);devices.setForeground(TEXT);
        JTextArea monitor=new JTextArea("Sélectionnez une manette puis cliquez sur « Tester les boutons ».");
        monitor.setEditable(false);monitor.setBackground(PANEL);monitor.setForeground(TEXT);
        monitor.setFont(new Font(Font.MONOSPACED,Font.PLAIN,12));
        JPanel center=new JPanel(new GridLayout(1,2,10,0));center.setOpaque(false);
        JPanel left=new JPanel(new BorderLayout(5,5));left.setOpaque(false);left.add(new JLabel("Manettes détectées"),BorderLayout.NORTH);left.add(new JScrollPane(devices),BorderLayout.CENTER);
        JPanel right=new JPanel(new BorderLayout(5,5));right.setOpaque(false);right.add(new JLabel("Test des boutons et axes"),BorderLayout.NORTH);right.add(new JScrollPane(monitor),BorderLayout.CENTER);
        center.add(left);center.add(right);root.add(center,BorderLayout.CENTER);
        JPanel options=settingsPage();Path config=HOME.resolve(".config/genios/gamepad.properties");
        Properties saved=new Properties();try{if(Files.isRegularFile(config))try(InputStream in=Files.newInputStream(config)){saved.load(in);}}catch(Exception ex){error(ex);}
        JSlider deadzone=new JSlider(0,40,parseInt(saved.getProperty("deadzone"),12));
        JSlider sensitivity=new JSlider(50,200,parseInt(saved.getProperty("sensitivity"),100));
        JCheckBox invertX=new JCheckBox("Inverser l’axe horizontal",Boolean.parseBoolean(saved.getProperty("invertX","false")));
        JCheckBox invertY=new JCheckBox("Inverser l’axe vertical",Boolean.parseBoolean(saved.getProperty("invertY","false")));
        invertX.setOpaque(false);invertY.setOpaque(false);invertX.setForeground(TEXT);invertY.setForeground(TEXT);
        deadzone.setMajorTickSpacing(10);deadzone.setPaintTicks(true);deadzone.setPaintLabels(true);
        sensitivity.setMajorTickSpacing(50);sensitivity.setPaintTicks(true);sensitivity.setPaintLabels(true);
        options.add(new JLabel("Zone morte des sticks : "+deadzone.getValue()+" %"));options.add(deadzone);
        options.add(new JLabel("Sensibilité : "+sensitivity.getValue()+" %"));options.add(sensitivity);
        options.add(invertX);options.add(invertY);
        JButton save=button("Enregistrer les réglages");
        save.addActionListener(e->{try{Files.createDirectories(config.getParent());Properties p=new Properties();
            p.setProperty("deadzone",Integer.toString(deadzone.getValue()));p.setProperty("sensitivity",Integer.toString(sensitivity.getValue()));
            p.setProperty("invertX",Boolean.toString(invertX.isSelected()));p.setProperty("invertY",Boolean.toString(invertY.isSelected()));
            try(OutputStream out=Files.newOutputStream(config)){p.store(out,"GeniOS gamepad settings");}
            JOptionPane.showMessageDialog(window,"Réglages enregistrés. Les jeux doivent lire ces paramètres pour les appliquer.");
        }catch(Exception ex){error(ex);}});
        JButton test=button("Tester les boutons");
        test.addActionListener(e->{String selected=devices.getSelectedValue();
            if(selected==null||!selected.startsWith("/dev/input/js")){monitor.setText("Aucune manette sélectionnée.");return;}
            String device=selected.substring(0,selected.indexOf(" — "));
            try{Process process=new ProcessBuilder("jstest","--event",device).redirectErrorStream(true).start();
                monitor.setText("Écoute de "+device+"… Appuyez sur les boutons et déplacez les sticks.\n");
                Thread reader=new Thread(()->{try(BufferedReader in=new BufferedReader(new InputStreamReader(process.getInputStream(),StandardCharsets.UTF_8))){
                    String line;while((line=in.readLine())!=null){String value=line;SwingUtilities.invokeLater(()->{monitor.append(value+"\n");monitor.setCaretPosition(monitor.getDocument().getLength());});}
                }catch(IOException ignored){}},"GeniOS-Gamepad-Test");reader.setDaemon(true);reader.start();window.putClientProperty("gamepad.process",process);
            }catch(Exception ex){monitor.setText("Test indisponible : "+ex.getMessage()+"\nVérifiez le paquet joystick et les droits /dev/input.");}});
        JButton refresh=button("Actualiser");refresh.addActionListener(e->refreshGamepadList(devicesModel));
        JButton bluetooth=button("Bluetooth / appairage");bluetooth.addActionListener(e->runExternal(List.of("bluetoothctl"),"Bluetooth — appairage de la manette"));
        JPanel actions=new JPanel(new FlowLayout(FlowLayout.LEFT));actions.setOpaque(false);actions.add(refresh);actions.add(test);actions.add(bluetooth);actions.add(save);
        JPanel south=new JPanel(new BorderLayout());south.setOpaque(false);south.add(options,BorderLayout.CENTER);south.add(actions,BorderLayout.SOUTH);root.add(south,BorderLayout.SOUTH);
        refreshGamepadList(devicesModel);
        javax.swing.Timer poll=new javax.swing.Timer(3000,e->refreshGamepadList(devicesModel));poll.start();
        window.addInternalFrameListener(new javax.swing.event.InternalFrameAdapter(){
            private void stop(){poll.stop();Object proc=window.getClientProperty("gamepad.process");if(proc instanceof Process p)p.destroyForcibly();}
            @Override public void internalFrameClosing(javax.swing.event.InternalFrameEvent e){stop();}
            @Override public void internalFrameClosed(javax.swing.event.InternalFrameEvent e){stop();}
        });
        window.setContentPane(root);window.revalidate();window.repaint();
    }

    private int parseInt(String value,int fallback){try{return Integer.parseInt(value);}catch(Exception ex){return fallback;}}

    private void refreshGamepadList(DefaultListModel<String> model){
        try{Path dev=Paths.get("/dev/input");if(!Files.isDirectory(dev)){model.clear();model.addElement("/dev/input indisponible");return;}
            List<Path> sticks;try(java.util.stream.Stream<Path> stream=Files.list(dev)){sticks=stream.filter(p->p.getFileName().toString().matches("js[0-9]+")).sorted().collect(Collectors.toList());}
            String selected=null;model.clear();
            for(Path stick:sticks){String name="Manette Linux";Path sys=Paths.get("/sys/class/input",stick.getFileName().toString(),"device/name");
                try{if(Files.isReadable(sys))name=Files.readString(sys).trim();}catch(Exception ignored){}
                model.addElement(stick+" — "+name);
            }
            if(sticks.isEmpty())model.addElement("Aucune manette détectée — connectez une manette USB ou Bluetooth.");
        }catch(Exception ex){model.clear();model.addElement("Erreur de détection : "+ex.getMessage());}
    }

    private void openSettings() {
        JInternalFrame w=createWindow("settings","Paramètres GeniOS",900,620);
        JPanel p=appPanel();
        JTabbedPane tabs=new JTabbedPane();

        JPanel system=settingsPage();
        system.add(info("Système","GeniOS Nebula — bureau natif Java"));
        system.add(info("Version Java",System.getProperty("java.version")));
        system.add(info("Architecture",System.getProperty("os.arch")+" / "+System.getProperty("os.name")));
        system.add(info("Processeurs détectés",Runtime.getRuntime().availableProcessors()+" cœur(s) logique(s)"));
        system.add(info("Session",System.getenv().getOrDefault("XDG_SESSION_TYPE","X11")+" — utilisateur "+System.getProperty("user.name")));
        tabs.addTab("Système",new JScrollPane(system));

        JPanel memory=settingsPage();
        memory.add(info("Mémoire JVM","Utilisée : "+formatSize(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())
                +" — maximum : "+formatSize(Runtime.getRuntime().maxMemory())));
        memory.add(info("Mémoire physique",readFirstLine(Paths.get("/proc/meminfo"))));
        JButton refreshMemory=button("Actualiser les informations");
        refreshMemory.addActionListener(e->{tabs.setComponentAt(1,new JScrollPane(buildMemoryPage()));});
        memory.add(refreshMemory);
        tabs.addTab("Mémoire",new JScrollPane(memory));

        JPanel gpu=buildGpuMemoryPage(w);
        tabs.addTab("GPU / VRAM",new JScrollPane(gpu));

        JPanel display=settingsPage();
        display.add(info("Écran","Paramètres d’affichage natifs — résolution, écrans connectés et actualisation."));
        String xrandrOutput=commandOutput("xrandr","--query");
        display.add(info("Moniteurs détectés",xrandrOutput));
        String outputName=xrandrOutput.lines().filter(line->line.contains(" connected"))
                .map(line->line.trim().split("\\s+")[0]).findFirst().orElse("");
        List<String> resolutions=xrandrOutput.lines().filter(line->line.matches("\\s+\\d{3,5}x\\d{3,5}.*"))
                .map(line->line.trim().split("\\s+")[0]).distinct().collect(Collectors.toList());
        JPanel resolutionRow=new JPanel(new FlowLayout(FlowLayout.LEFT,8,5));resolutionRow.setOpaque(false);
        resolutionRow.add(new JLabel("Résolution :"));
        JComboBox<String> resolutionChoice=new JComboBox<>(resolutions.toArray(new String[0]));
        resolutionChoice.setPreferredSize(new Dimension(150,32));
        resolutionRow.add(resolutionChoice);
        JButton applyResolution=button("Appliquer");
        applyResolution.setEnabled(!outputName.isBlank()&&!resolutions.isEmpty());
        applyResolution.addActionListener(e->{Object selected=resolutionChoice.getSelectedItem();if(selected!=null)
            runExternal(List.of("xrandr","--output",outputName,"--mode",selected.toString()),"Résolution");});
        resolutionRow.add(applyResolution);display.add(resolutionRow);
        display.add(info("Mode d’emploi","Branchez l’écran externe avant l’actualisation. La liste présente les modes réellement annoncés par le pilote."));
        JButton refreshDisplay=button("Actualiser les écrans");
        refreshDisplay.addActionListener(e->{display.removeAll();display.add(info("Moniteurs détectés",commandOutput("xrandr","--query")));
            display.add(info("Conseil","Fermez puis rouvrez cette page pour recharger les résolutions disponibles."));
            display.revalidate();display.repaint();});
        display.add(refreshDisplay);
        tabs.addTab("Écran",new JScrollPane(display));

        JPanel sound=settingsPage();
        sound.add(info("Audio",commandOutput("pactl","info")));
        JCheckBox uiSoundToggle = new JCheckBox("Activer les sons de l’interface (clics, fenêtres et défilement)", uiSoundsEnabled);
        uiSoundToggle.setOpaque(false); uiSoundToggle.setForeground(TEXT); uiSoundToggle.setFocusPainted(false);
        uiSoundToggle.addActionListener(e -> setUiSoundsEnabled(uiSoundToggle.isSelected()));
        sound.add(uiSoundToggle);
        sound.add(info("Sons GeniOS", "Effets légers générés localement : clic, ouverture de fenêtre et défilement. Aucun téléchargement audio requis."));
        sound.add(info("Contrôle du son","Le panneau audio apparaît si PulseAudio/PipeWire est installé."));
        JButton audioPanel=button("Ouvrir le contrôle audio");
        audioPanel.addActionListener(e->runExternal(List.of("pavucontrol"),"Audio"));
        sound.add(audioPanel);
        tabs.addTab("Son",new JScrollPane(sound));

        JPanel network=settingsPage();
        network.add(info("Réseau",commandOutput("nmcli","general","status")));
        network.add(info("Wi-Fi",commandOutput("nmcli","radio","wifi")));
        JPanel networkActions=new JPanel(new FlowLayout(FlowLayout.LEFT));networkActions.setOpaque(false);
        JButton wifiOn=button("Activer Wi-Fi"),wifiOff=button("Désactiver Wi-Fi"),networkEditor=button("Connexions");
        wifiOn.addActionListener(e->runExternal(List.of("nmcli","radio","wifi","on"),"Wi-Fi"));
        wifiOff.addActionListener(e->runExternal(List.of("nmcli","radio","wifi","off"),"Wi-Fi"));
        networkEditor.addActionListener(e->runExternal(List.of("nm-connection-editor"),"Connexions"));
        networkActions.add(wifiOn);networkActions.add(wifiOff);networkActions.add(networkEditor);network.add(networkActions);
        tabs.addTab("Connexion / Wi-Fi",new JScrollPane(network));

        JPanel devices=settingsPage();
        devices.add(info("Périphériques d’entrée",commandOutput("sh","-c","ls -l /dev/input 2>/dev/null")));
        devices.add(info("USB",commandOutput("lsusb")));
        devices.add(info("Bluetooth",commandOutput("bluetoothctl","show")));
        devices.add(info("Souris","Réglez la vitesse du pointeur ci-dessous. Le réglage est appliqué à la session X11."));
        JSlider mouseSpeed=new JSlider(0,20,10);mouseSpeed.setMajorTickSpacing(5);mouseSpeed.setPaintTicks(true);mouseSpeed.setPaintLabels(true);
        mouseSpeed.addChangeListener(e->{if(!mouseSpeed.getValueIsAdjusting())runExternal(List.of("xset","m",String.format(Locale.US,"%.1f",0.5+mouseSpeed.getValue()/20.0),"0"),"Souris");});
        devices.add(new JLabel("Vitesse du pointeur"));devices.add(mouseSpeed);
        tabs.addTab("Périphériques",new JScrollPane(devices));
        JPanel gamepads=settingsPage();
        gamepads.add(info("Manettes de jeu","Configuration native des manettes USB et Bluetooth pour les jeux GeniOS."));
        JButton openGamepads=button("Ouvrir les réglages des manettes");
        openGamepads.addActionListener(e->openGamepadSettings());
        gamepads.add(openGamepads);
        tabs.addTab("Manettes",new JScrollPane(gamepads));

        JPanel appearance=settingsPage();
        appearance.add(info("Apparence GeniOS Nebula","Choisissez une interface sombre immersive, claire lumineuse ou automatique selon l’heure."));
        JComboBox<String> themeChoice=new JComboBox<>(new String[]{"Sombre","Clair","Automatique"});
        themeChoice.setSelectedItem("light".equals(activeTheme)?"Clair":"auto".equals(activeTheme)?"Automatique":"Sombre");
        appearance.add(new JLabel("Thème de l’interface"));appearance.add(themeChoice);
        JButton applyThemeButton=button("Appliquer le thème");
        applyThemeButton.addActionListener(e->{String selected=switch(themeChoice.getSelectedIndex()){case 1->"light";case 2->"auto";default->"dark";};
            try{Files.createDirectories(ROOT.resolve("Settings"));Files.writeString(ROOT.resolve("Settings/theme.txt"),selected,StandardCharsets.UTF_8);applyTheme(selected,true);}catch(Exception ex){error(ex);}});
        appearance.add(applyThemeButton);
        appearance.add(info("Identité visuelle","Contraste adapté, panneaux harmonisés, accents cyan et fenêtres cohérentes."));
        tabs.addTab("Apparence",new JScrollPane(appearance));

        JPanel personalization=settingsPage();
        personalization.add(info("Fond d’écran du bureau","Les fonds fournis avec GeniOS sont disponibles hors ligne. Sélectionnez une vignette pour l’appliquer immédiatement."));
        JButton wallpaper=button("Parcourir les images…");
        wallpaper.addActionListener(e->chooseWallpaper());
        personalization.add(wallpaper);
        JButton openWallpaperFolder=button("Ouvrir le dossier des fonds personnels");
        openWallpaperFolder.addActionListener(e->{try{Files.createDirectories(HOME.resolve("Pictures/Wallpapers"));openExplorer(HOME.resolve("Pictures/Wallpapers"));}catch(IOException ex){error(ex);}});
        personalization.add(openWallpaperFolder);
        Path bundledFolder=Paths.get("/usr/share/genios/wallpapers");
        Path personalFolder=HOME.resolve("Pictures/Wallpapers");
        for(Path folder:List.of(bundledFolder,personalFolder)) {
            if(Files.isDirectory(folder)) {
                try(DirectoryStream<Path> images=Files.newDirectoryStream(folder)) {
                    for(Path image:images) if(Files.isRegularFile(image)&&image.getFileName().toString().matches("(?i).*\\.(png|jpg|jpeg|bmp|gif|webp)$")) {
                        JButton pick=button("Utiliser : "+image.getFileName());
                        pick.addActionListener(e->applyWallpaper(image));
                        personalization.add(pick);
                    }
                } catch(IOException ex) { personalization.add(info("Fonds d’écran",ex.getMessage())); }
            }
        }
        personalization.add(info("Affichage du bureau","Réglez la résolution, les écrans connectés et le mode d’affichage dans l’onglet Écran."));
        personalization.add(info("Icônes du bureau","Les nouveaux dossiers et fichiers créés depuis le clic droit apparaissent à l’emplacement du clic."));

        tabs.addTab("Personnalisation",new JScrollPane(personalization));

        JPanel language=settingsPage();
        JComboBox<String> languageChoice=new JComboBox<>(new String[]{"Français","English"});
        String currentLanguage="Français";
        try { if(Files.exists(ROOT.resolve("Settings/language.txt"))&&Files.readString(ROOT.resolve("Settings/language.txt")).trim().startsWith("en"))currentLanguage="English"; } catch(IOException ignored) {}
        languageChoice.setSelectedItem(currentLanguage);
        language.add(info("Langue de l’interface","Le choix sera appliqué au prochain démarrage du système."));
        JButton saveLanguage=button("Enregistrer la langue");
        saveLanguage.addActionListener(e->{try{Files.createDirectories(ROOT.resolve("Settings"));Files.writeString(ROOT.resolve("Settings/language.txt"),"English".equals(languageChoice.getSelectedItem())?"en":"fr",StandardCharsets.UTF_8);JOptionPane.showMessageDialog(w,"Langue enregistrée. Redémarrez GeniOS pour appliquer le réglage.");}catch(Exception ex){error(ex);}});
        language.add(languageChoice);language.add(saveLanguage);
        tabs.addTab("Langue",new JScrollPane(language));

        JPanel sharing=settingsPage();
        sharing.add(info("Partage","Le panneau central est prêt. Les services de partage réseau et de fichiers doivent être activés dans les prochaines versions."));
        sharing.add(info("Sécurité","Aucun dossier personnel n’est partagé automatiquement."));
        tabs.addTab("Partage",new JScrollPane(sharing));

        JPanel apps=settingsPage();
        apps.add(info("Applications", "Les applications natives et les paquets .MDC sont gérés séparément."));
        apps.add(info("Jeux .MDC","Le moteur WebView prend en charge les applications HTML/CSS/JavaScript embarquées."));
        apps.add(info("Performances","Le bureau privilégie la compatibilité logicielle. Les performances 3D dépendent du pilote graphique et de Mesa."));
        JButton manageApps=button("Gérer les applications .MDC");manageApps.addActionListener(e->openMdcManager());apps.add(manageApps);
        tabs.addTab("Jeux & applications",new JScrollPane(apps));

        JPanel storage=settingsPage();
        storage.add(info("Mémoire interne — espace utilisateur",storageSummary(HOME)));
        List<Path> externalVolumes=mountedExternalRoots();
        if(externalVolumes.isEmpty())storage.add(info("Mémoire externe","Aucun disque ou clé USB monté actuellement."));
        for(Path volume:externalVolumes)storage.add(info("Stockage externe — "+volume,storageSummary(volume)));
        tabs.addTab("Stockage",new JScrollPane(storage));

        JPanel typography=settingsPage();
        String[] fontFamilies=GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        JComboBox<String> fontFamily=new JComboBox<>(fontFamilies);
        JSlider fontSize=new JSlider(10,24,14);fontSize.setMajorTickSpacing(2);fontSize.setPaintTicks(true);fontSize.setPaintLabels(true);
        String savedFamily="SansSerif";int savedSize=14;
        try{
            Path fontFile=ROOT.resolve("Settings/font.txt");
            if(Files.isRegularFile(fontFile)){
                String[] values=Files.readString(fontFile,StandardCharsets.UTF_8).trim().split(",",2);
                if(values.length>0)savedFamily=values[0];
                if(values.length>1)savedSize=Integer.parseInt(values[1]);
            }
        }catch(Exception ignored){}
        fontFamily.setSelectedItem(savedFamily);fontSize.setValue(Math.max(10,Math.min(24,savedSize)));
        typography.add(info("Police de l’interface","Choisissez la famille et la taille du texte dans les fenêtres et menus GeniOS."));
        typography.add(new JLabel("Famille de police"));typography.add(fontFamily);
        typography.add(new JLabel("Taille : "+fontSize.getValue()+" pt"));typography.add(fontSize);
        JButton applyFont=button("Appliquer et enregistrer");
        applyFont.addActionListener(e->{
            String family=(String)fontFamily.getSelectedItem();int size=fontSize.getValue();
            try{
                Files.createDirectories(ROOT.resolve("Settings"));
                Files.writeString(ROOT.resolve("Settings/font.txt"),family+","+size,StandardCharsets.UTF_8);
                applyUIFont(new Font(family,Font.PLAIN,size));
                JOptionPane.showMessageDialog(w,"Police appliquée et enregistrée.");
            }catch(Exception ex){error(ex);}
        });
        typography.add(applyFont);
        tabs.addTab("Police & texte",new JScrollPane(typography));

        JPanel about=settingsPage();
        about.add(info("GeniOS Nebula","Bureau natif Java — système live"));
        about.add(info("Base système","Noyau Linux, Xorg, libinput et runtime Java"));
        about.add(info("Applications","Applications natives + paquets .MDC"));
        about.add(info("Projet","GeniOS — Madec"));
        tabs.addTab("À propos",new JScrollPane(about));

        JPanel cards=new JPanel(new GridLayout(0,3,12,12));
        cards.setBackground(BG);cards.setBorder(new EmptyBorder(14,14,14,14));
        for(int i=0;i<tabs.getTabCount();i++){
            final Component pageComponent=tabs.getComponentAt(i);String title=tabs.getTitleAt(i);
            JButton card=new JButton("<html><div style='font-size:27px;color:#8ee7ff'>"+settingsGlyph(title)
                    +"</div><div style='font-size:13px;color:#f1edff'>"+title+"</div></html>");
            card.setPreferredSize(new Dimension(190,112));card.setBackground(PANEL2);card.setForeground(TEXT);
            card.setFocusPainted(false);card.setBorder(new CompoundBorder(new LineBorder(new Color(110,90,210,150),1,true),new EmptyBorder(14,8,14,8)));
            card.addActionListener(e->{
                JInternalFrame detail=createWindow("settings-page:"+title,title,760,520);
                JPanel page=new JPanel(new BorderLayout());page.setBackground(BG);
                page.add(pageComponent,BorderLayout.CENTER);
                detail.setContentPane(page);detail.revalidate();detail.repaint();
            });
            cards.add(card);
        }
        p.add(new JScrollPane(cards),BorderLayout.CENTER);
        w.setContentPane(p);
        w.revalidate();w.repaint();
    }

    private void loadThemePreference(){
        try{Path file=ROOT.resolve("Settings/theme.txt");if(Files.isRegularFile(file))activeTheme=Files.readString(file,StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);}catch(Exception ignored){}
        if(!Set.of("dark","light","auto").contains(activeTheme))activeTheme="dark";
    }
    private void applyTheme(String requested,boolean refreshWindows){
        activeTheme=requested;
        boolean light="light".equals(requested)||("auto".equals(requested)&&LocalDateTime.now().getHour()>=7&&LocalDateTime.now().getHour()<19);
        BG=light?new Color(235,243,250):new Color(5,10,20);PANEL=light?new Color(250,253,255):new Color(11,20,36);
        PANEL2=light?new Color(218,232,244):new Color(15,31,52);CYAN=light?new Color(0,125,170):new Color(56,189,248);
        TEXT=light?new Color(20,38,55):new Color(230,242,255);
        UIManager.put("Panel.background",BG);UIManager.put("OptionPane.background",PANEL);UIManager.put("OptionPane.messageForeground",TEXT);
        UIManager.put("TabbedPane.background",PANEL);UIManager.put("TabbedPane.foreground",TEXT);UIManager.put("TabbedPane.selected",PANEL2);
        UIManager.put("TextField.background",PANEL);UIManager.put("TextField.foreground",TEXT);UIManager.put("TextField.caretForeground",CYAN);
        UIManager.put("List.background",PANEL);UIManager.put("List.foreground",TEXT);UIManager.put("Table.background",PANEL);UIManager.put("Table.foreground",TEXT);
        UIManager.put("Button.background",PANEL2);UIManager.put("Button.foreground",TEXT);UIManager.put("Label.foreground",TEXT);
        UIManager.put("ScrollBar.track",BG);UIManager.put("ScrollBar.thumb",light?new Color(120,155,180):new Color(74,95,145));
        if(refreshWindows&&frame!=null){frame.getContentPane().setBackground(BG);SwingUtilities.updateComponentTreeUI(frame);
            for(JInternalFrame window:windows.values())SwingUtilities.updateComponentTreeUI(window);desktop.repaint();}
        System.out.println("[GENIOS_THEME] Thème appliqué : "+requested+(light?" (clair)":" (sombre)"));
    }

    private String settingsGlyph(String title){
        if(title.contains("Système"))return "◈";if(title.contains("Mémoire")||title.contains("Stockage"))return "▤";
        if(title.contains("Écran"))return "▣";if(title.contains("Son"))return "♫";
        if(title.contains("Connexion"))return "⌁";if(title.contains("Périphériques"))return "⌘";
        if(title.contains("Personnalisation"))return "✧";if(title.contains("Langue"))return "文";
        if(title.contains("Partage"))return "⇄";if(title.contains("applications"))return "◇";
        if(title.contains("Police"))return "Aa";return "✦";
    }

    private void applyUIFont(Font font){
        UIDefaults defaults=UIManager.getLookAndFeelDefaults();
        for(Object key:Collections.list(defaults.keys())){
            Object value=defaults.get(key);
            if(value instanceof Font old)defaults.put(key,new Font(font.getFamily(),old.getStyle(),font.getSize()));
        }
        SwingUtilities.updateComponentTreeUI(frame);
        for(JInternalFrame window:windows.values())SwingUtilities.updateComponentTreeUI(window);
    }

    private JPanel buildGpuMemoryPage(JInternalFrame owner) {
        JPanel page=settingsPage();
        JLabel gpuInfo=new JLabel();
        JLabel memoryInfo=new JLabel();
        JLabel driverInfo=new JLabel();
        for(JLabel label:List.of(gpuInfo,memoryInfo,driverInfo)) {
            label.setForeground(TEXT);
            label.setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        page.add(info("Assistant GPU / VRAM",
                "Surveille la mémoire graphique et prépare des profils économes. Cet outil ne peut pas augmenter la VRAM physique."));
        page.add(gpuInfo);
        page.add(memoryInfo);
        page.add(driverInfo);
        JButton refresh=button("Actualiser les informations GPU");
        page.add(refresh);

        Path config=HOME.resolve(".config/genios/gpu-performance.properties");
        Properties saved=new Properties();
        try { if(Files.isRegularFile(config))try(InputStream in=Files.newInputStream(config)){saved.load(in);} }
        catch(Exception ex) { System.err.println("GPU settings read: "+ex.getMessage()); }

        String legacyMode=saved.getProperty("mode",
                Boolean.parseBoolean(saved.getProperty("enabled","true"))?"auto":"off");
        JComboBox<String> gpuMode=new JComboBox<>(new String[]{
                "Automatique","Performance","Équilibré","Économie","Désactivé"});
        Map<String,String> gpuModeLabels=Map.of(
                "auto","Automatique","performance","Performance","balanced","Équilibré",
                "economy","Économie","off","Désactivé");
        gpuMode.setSelectedItem(gpuModeLabels.getOrDefault(legacyMode,"Automatique"));
        page.add(new JLabel("Mode GPU pour les jeux .MDC"));
        page.add(gpuMode);
        page.add(info("Mode automatique",
                "GeniOS surveille la mémoire graphique disponible et adapte le profil des jeux compatibles. "
                +"Le mode choisi ici est aussi modifiable depuis les réglages rapides."));
        JCheckBox economy=new JCheckBox("Activer le profil économie graphique",
                Boolean.parseBoolean(saved.getProperty("economy","false")));
        JCheckBox streaming=new JCheckBox("Privilégier le chargement progressif des ressources",
                Boolean.parseBoolean(saved.getProperty("streaming","true")));
        JCheckBox shadows=new JCheckBox("Réduire les ombres et effets coûteux",
                Boolean.parseBoolean(saved.getProperty("reducedEffects","true")));
        for(JCheckBox box:List.of(economy,streaming,shadows)) {
            box.setOpaque(false); box.setForeground(TEXT); box.setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        JComboBox<String> textures=new JComboBox<>(new String[]{"Très faible","Faible","Moyenne","Élevée"});
        textures.setSelectedItem(saved.getProperty("textureQuality","Moyenne"));
        JComboBox<String> scale=new JComboBox<>(new String[]{"50 %","60 %","70 %","80 %","90 %","100 %"});
        scale.setSelectedItem(saved.getProperty("renderScale","100 %"));
        JComboBox<String> fps=new JComboBox<>(new String[]{"30 FPS","45 FPS","60 FPS","Illimité"});
        fps.setSelectedItem(saved.getProperty("fpsLimit","60 FPS"));
        page.add(info("Profil de performance","Ces préférences sont enregistrées pour les jeux et applications GeniOS qui prennent en charge le profil GPU."));
        page.add(economy); page.add(streaming); page.add(shadows);
        page.add(new JLabel("Qualité des textures")); page.add(textures);
        page.add(new JLabel("Échelle de rendu")); page.add(scale);
        page.add(new JLabel("Limite d’images par seconde")); page.add(fps);
        JButton save=button("Enregistrer le profil GPU");
        save.addActionListener(e->{
            Properties values=new Properties();
            String selectedMode=String.valueOf(gpuMode.getSelectedItem());
            String modeValue=switch(selectedMode) {
                case "Performance" -> "performance";
                case "Équilibré" -> "balanced";
                case "Économie" -> "economy";
                case "Désactivé" -> "off";
                default -> "auto";
            };
            values.setProperty("mode",modeValue);
            values.setProperty("enabled",Boolean.toString(!"off".equals(modeValue)));
            values.setProperty("economy",Boolean.toString(economy.isSelected()));
            values.setProperty("streaming",Boolean.toString(streaming.isSelected()));
            values.setProperty("reducedEffects",Boolean.toString(shadows.isSelected()));
            values.setProperty("textureQuality",String.valueOf(textures.getSelectedItem()));
            values.setProperty("renderScale",String.valueOf(scale.getSelectedItem()));
            values.setProperty("fpsLimit",String.valueOf(fps.getSelectedItem()));
            try {
                Files.createDirectories(config.getParent());
                try(OutputStream out=Files.newOutputStream(config)){values.store(out,"GeniOS GPU performance preferences");}
                JOptionPane.showMessageDialog(owner,
                        "Profil GPU enregistré.\nIl sera appliqué par les jeux et applications GeniOS compatibles.",
                        "Assistant GPU",JOptionPane.INFORMATION_MESSAGE);
            } catch(Exception ex) { error(ex); }
        });
        page.add(save);
        page.add(info("Limite importante",
                "Les jeux externes ne peuvent pas être optimisés automatiquement depuis les paramètres. "
                +"Les gains réels nécessitent que leur moteur lise ces préférences et gère le streaming, les LOD et la compression."));
        Runnable update=()->{
            gpuInfo.setText("GPU : "+detectGpuName());
            memoryInfo.setText("<html><div style='width:700px'>Mémoire graphique : "+readGpuMemory()+"</div></html>");
            driverInfo.setText("<html><div style='width:700px'>Pilote / rendu : "+detectGpuDriver()+"</div></html>");
        };
        refresh.addActionListener(e->update.run());
        update.run();
        javax.swing.Timer monitor=new javax.swing.Timer(5000,e->update.run());
        monitor.start();
        owner.addInternalFrameListener(new InternalFrameAdapter() {
            @Override public void internalFrameClosed(InternalFrameEvent e) { monitor.stop(); }
        });
        return page;
    }

    private String detectGpuName() {
        String nvidia=commandOutput("nvidia-smi","--query-gpu=name","--format=csv,noheader");
        if(!nvidia.startsWith("Aucune information")&&!nvidia.startsWith("Non disponible")&&!nvidia.isBlank())return nvidia;
        String pci=commandOutput("sh","-c","lspci 2>/dev/null | grep -Ei 'VGA compatible controller|3D controller|Display controller' | head -n 3");
        return pci.isBlank()||pci.startsWith("Aucune information")?"GPU non identifié (pilote ou lspci indisponible)":pci.replace("\n"," • ");
    }

    private String readGpuMemory() {
        String nvidia=commandOutput("nvidia-smi","--query-gpu=memory.used,memory.total","--format=csv,noheader,nounits");
        if(!nvidia.startsWith("Aucune information")&&!nvidia.startsWith("Non disponible")&&!nvidia.isBlank())
            return "NVIDIA : "+nvidia.replace(",", " /")+" MiB utilisés / total (si le pilote NVIDIA est actif).";
        Path drm=Paths.get("/sys/class/drm");
        try(DirectoryStream<Path> cards=Files.newDirectoryStream(drm,"card[0-9]*")) {
            for(Path card:cards) {
                Path device=card.resolve("device");
                Path used=device.resolve("mem_info_vram_used"), total=device.resolve("mem_info_vram_total");
                if(Files.isReadable(used)&&Files.isReadable(total)) {
                    long u=Long.parseLong(Files.readString(used).trim());
                    long t=Long.parseLong(Files.readString(total).trim());
                    return card.getFileName()+ " : "+formatSize(u)+" utilisés / "+formatSize(t)+" dédiés.";
                }
            }
        } catch(Exception ignored) { }
        String intel=commandOutput("sh","-c","grep -E 'MemTotal|MemAvailable|SwapTotal|SwapFree' /proc/meminfo");
        return "VRAM dédiée non exposée par le pilote. GPU intégré ou mémoire partagée possible. RAM système : "
                +intel.replace("\n"," • ");
    }

    private String detectGpuDriver() {
        String renderer=commandOutput("sh","-c","glxinfo -B 2>/dev/null | grep -E 'OpenGL vendor|OpenGL renderer|OpenGL version' | head -n 3");
        if(renderer.isBlank()||renderer.startsWith("Aucune information"))return "Informations OpenGL indisponibles (glxinfo absent ou session graphique limitée).";
        return renderer.replace("\n"," • ");
    }

    private JPanel settingsPage() {
        JPanel panel=new JPanel();
        panel.setLayout(new BoxLayout(panel,BoxLayout.Y_AXIS));
        panel.setBackground(BG);
        panel.setBorder(new EmptyBorder(12,12,12,12));
        return panel;
    }

    private JPanel buildMemoryPage() {
        JPanel page=settingsPage();
        page.add(info("Mémoire JVM","Utilisée : "+formatSize(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())
                +" — maximum : "+formatSize(Runtime.getRuntime().maxMemory())));
        page.add(info("Mémoire physique",readFirstLine(Paths.get("/proc/meminfo"))));
        return page;
    }

    private String readFirstLine(Path file) {
        try { return Files.readAllLines(file).stream().findFirst().orElse("Information indisponible"); }
        catch(Exception ex) { return "Information indisponible"; }
    }

    private String commandOutput(String... command) {
        try {
            Process process=new ProcessBuilder(command).redirectErrorStream(true).start();
            if(!process.waitFor(2,java.util.concurrent.TimeUnit.SECONDS)){process.destroyForcibly();return "Service indisponible ou délai dépassé.";}
            String output=new String(process.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
            return output.isEmpty()?"Aucune information retournée (outil/service absent).":output;
        } catch(Exception ex) { return "Non disponible : "+ex.getMessage(); }
    }
    private JPanel info(String title,String value){JPanel p=new JPanel(new BorderLayout());p.setBackground(PANEL);p.setBorder(new CompoundBorder(new LineBorder(new Color(56,189,248,60)),new EmptyBorder(10,12,10,12)));JLabel a=new JLabel(title);a.setForeground(CYAN);JLabel b=new JLabel(value);b.setForeground(TEXT);p.add(a,BorderLayout.NORTH);p.add(b,BorderLayout.CENTER);return p;}
    private void about(){
        String version="Version non renseignée";
        try{Path file=ROOT.resolve("VERSION");if(Files.isRegularFile(file))version=Files.readString(file,StandardCharsets.UTF_8).trim();}
        catch(Exception ignored){}
        String details="GeniOS Nebula  •  "+version
                +"\nBureau natif Java 21 / Swing"
                +"\nArchitecture : "+System.getProperty("os.arch")
                +"\nJava : "+System.getProperty("java.version")
                +"\nSystème : "+System.getProperty("os.name")+" "+System.getProperty("os.version")
                +"\nApplications natives et paquets .MDC"
                +"\nApplications Web : HTML / CSS / JavaScript / WebGL"
                +"\n\nLe noyau Linux et les pilotes assurent la compatibilité matérielle."
                +"\nProjet GeniOS — Madec";
        JOptionPane.showMessageDialog(frame,details,"À propos de GeniOS",JOptionPane.INFORMATION_MESSAGE);
    }

    private boolean safePath(Path p) {
        if(p==null)return false;
        Path n=p.toAbsolutePath().normalize();
        if(n.startsWith(HOME.toAbsolutePath().normalize())
                ||n.startsWith(APPS.toAbsolutePath().normalize()))return true;
        for(Path volume:mountedExternalRoots())
            if(n.startsWith(volume.toAbsolutePath().normalize()))return true;
        return false;
    }
    private void openTerminal() {
        JInternalFrame w=createWindow("terminal","Terminal GeniOS",760,480);
        JPanel panel=appPanel();
        JTextArea output=new JTextArea();
        output.setEditable(false);
        output.setBackground(new Color(2,8,18));
        output.setForeground(new Color(134,239,172));
        output.setCaretColor(CYAN);
        output.setFont(new Font(Font.MONOSPACED,Font.PLAIN,13));
        JTextField input=new JTextField();
        Path[] workingDirectory={HOME};
        panel.add(new JScrollPane(output),BorderLayout.CENTER);
        panel.add(input,BorderLayout.SOUTH);
        w.setContentPane(panel);
        output.append("Terminal GeniOS — utilisateur genios\n");
        input.addActionListener(event->{
            String command=input.getText().trim();
            input.setText("");
            if(command.isEmpty())return;
            output.append(workingDirectory[0]+" $ "+command+"\n");
            if(command.equals("exit")){w.dispose();return;}
            if(command.equals("pwd")){
                output.append(workingDirectory[0]+"\n");
                return;
            }
            if(command.equals("cd")||command.startsWith("cd ")){
                String target=command.length()>2?command.substring(3).trim():HOME.toString();
                try{
                    Path candidate=Paths.get(target);
                    if(!candidate.isAbsolute())candidate=workingDirectory[0].resolve(candidate);
                    Path resolved=candidate.toRealPath();
                    if(!Files.isDirectory(resolved))throw new IOException("Ce chemin n'est pas un dossier.");
                    if(!safePath(resolved))throw new IOException("Accès refusé hors des dossiers utilisateur et du stockage externe.");
                    workingDirectory[0]=resolved;
                }catch(Exception ex){output.append("cd : "+ex.getMessage()+"\n");}
                return;
            }
            final Path directory=workingDirectory[0];
            Thread worker=new Thread(()->{
                try{
                    ProcessBuilder builder=new ProcessBuilder("/bin/sh","-c",command);
                    builder.directory(directory.toFile());
                    builder.redirectErrorStream(true);
                    Process process=builder.start();
                    try(BufferedReader stream=new BufferedReader(new InputStreamReader(process.getInputStream(),StandardCharsets.UTF_8))){
                        String line;
                        while((line=stream.readLine())!=null){
                            String text=line;
                            SwingUtilities.invokeLater(()->{output.append(text+"\n");output.setCaretPosition(output.getDocument().getLength());});
                        }
                    }
                    int status=process.waitFor();
                    SwingUtilities.invokeLater(()->output.append("[code "+status+"]\n"));
                }catch(Exception ex){SwingUtilities.invokeLater(()->output.append("Erreur : "+ex.getMessage()+"\n"));}
            },"GeniOS-Terminal-Command");
            worker.setDaemon(true);
            worker.start();
        });
        w.revalidate();w.repaint();
    }

    private void runExternal(List<String> command,String title){try{new ProcessBuilder(command).start();}catch(Exception ex){error(ex);}}
    private void error(Exception ex){JOptionPane.showMessageDialog(frame,ex.getMessage(),"GeniOS — Erreur",JOptionPane.ERROR_MESSAGE);}
    private static void deleteTree(Path p)throws IOException{if(!Files.exists(p))return;Files.walkFileTree(p,new SimpleFileVisitor<>(){public FileVisitResult visitFile(Path f,BasicFileAttributes a)throws IOException{Files.delete(f);return FileVisitResult.CONTINUE;}public FileVisitResult postVisitDirectory(Path d,IOException e)throws IOException{if(e!=null)throw e;Files.delete(d);return FileVisitResult.CONTINUE;}});}
    private static void copyTree(Path src,Path dst)throws IOException{if(Files.isDirectory(src)){Files.walkFileTree(src,new SimpleFileVisitor<>(){public FileVisitResult preVisitDirectory(Path d,BasicFileAttributes a)throws IOException{Files.createDirectories(dst.resolve(src.relativize(d)));return FileVisitResult.CONTINUE;}public FileVisitResult visitFile(Path f,BasicFileAttributes a)throws IOException{Files.copy(f,dst.resolve(src.relativize(f)),StandardCopyOption.REPLACE_EXISTING,LinkOption.NOFOLLOW_LINKS);return FileVisitResult.CONTINUE;}});}else Files.copy(src,dst,StandardCopyOption.REPLACE_EXISTING);}
    private static String formatSize(long n){if(n<1024)return n+" B";double v=n;String[] u={"B","KB","MB","GB","TB"};int i=0;while(v>=1024&&i<u.length-1){v/=1024;i++;}return new DecimalFormat("0.0").format(v)+" "+u[i];}
}