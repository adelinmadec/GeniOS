package genios.desktop;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.*;
import javax.swing.filechooser.FileSystemView;
import java.awt.*;
import java.awt.event.*;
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
    private static final Color BG = new Color(5, 10, 20);
    private static final Color PANEL = new Color(11, 20, 36);
    private static final Color PANEL2 = new Color(15, 31, 52);
    private static final Color CYAN = new Color(56, 189, 248);
    private static final Color TEXT = new Color(230, 242, 255);
    private static final Path ROOT = Paths.get("/opt/genios");
    private static final Path HOME = Paths.get(System.getenv().getOrDefault("HOME", "/opt/genios/Users"));
    private static final Path APPS = ROOT.resolve("Applications");
    private static final class WallpaperDesktop extends JDesktopPane {
        private Image wallpaper;
        WallpaperDesktop() { setOpaque(true); setBackground(BG); }
        void setWallpaper(Path imagePath) throws IOException {
            Image loaded = javax.imageio.ImageIO.read(imagePath.toFile());
            if (loaded == null) throw new IOException("Format d'image non pris en charge.");
            wallpaper = loaded; repaint();
        }
        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            if (wallpaper != null) {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(wallpaper, 0, 0, w, h, this);
                g.setColor(new Color(3, 8, 18, 112)); g.fillRect(0, 0, w, h);
            } else {
                g.setPaint(new GradientPaint(0, 0, new Color(5, 10, 28), w, h, new Color(22, 9, 48)));
                g.fillRect(0, 0, w, h);
                g.setPaint(new RadialGradientPaint(new Point(w / 2, h / 2), Math.max(180, h * .72f),
                        new float[]{0f, .42f, 1f}, new Color[]{new Color(66, 35, 130, 105),
                        new Color(20, 90, 140, 48), new Color(5, 10, 28, 0)}));
                g.fillRect(0, 0, w, h);
            }
            // The Nebula half-orbit belongs to the wallpaper center, never to the taskbar.
            int diameter = Math.min(w * 2 / 3, h * 2 / 3);
            int cx = w / 2, cy = h / 2 + h / 12;
            g.setStroke(new BasicStroke(2.2f));
            g.setColor(new Color(104, 74, 220, 90));
            g.drawArc(cx - diameter / 2, cy - diameter / 2, diameter, diameter, 18, 144);
            g.setStroke(new BasicStroke(1.0f));
            g.setColor(new Color(75, 210, 255, 75));
            g.drawArc(cx - diameter / 2 + 18, cy - diameter / 2 + 18, diameter - 36, diameter - 36, 18, 144);
            g.setPaint(new RadialGradientPaint(new Point(cx, cy), Math.max(80, diameter / 2f),
                    new float[]{0f, 1f}, new Color[]{new Color(155, 70, 255, 34), new Color(10, 20, 50, 0)}));
            g.fillOval(cx - diameter / 2, cy - diameter / 2, diameter, diameter);
            g.dispose();
        }
    }

    private final JFrame frame = new JFrame("GeniOS Nebula");
    private final WallpaperDesktop desktop = new WallpaperDesktop();
    private final JPanel taskApps = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 5));
    private JLabel clockLabel;
    private final Map<String,JInternalFrame> windows = new LinkedHashMap<>();
    private List<Path> clipboardPaths = new ArrayList<>();
    private boolean clipboardCut;
    private static volatile boolean desktopReady;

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
        System.out.println("[GENIOS_DESKTOP] Initialisation de la fenêtre principale");
        System.out.flush();
        try { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()); } catch (Exception error) {
            System.err.println("[GENIOS_DESKTOP] LookAndFeel système indisponible: " + error);
        }
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setUndecorated(true);
        frame.setBackground(BG);
        desktop.setBackground(BG);
        desktop.setDragMode(JDesktopPane.OUTLINE_DRAG_MODE);
        desktop.setLayout(null);
        frame.setContentPane(new JPanel(new BorderLayout()) {{
            setBackground(BG);
            add(desktop, BorderLayout.CENTER);
            add(buildTaskbar(), BorderLayout.SOUTH);
        }});
        addDesktopIcon("📁", "Explorateur", () -> openExplorer(HOME));
        addDesktopIcon("▦", "Applications MDC", this::openMdcManager);
        addDesktopIcon("⚙", "Paramètres", this::openSettings);
        addDesktopIcon("▤", "Documents", () -> openExplorer(HOME.resolve("Documents")));
        addDesktopIcon("⬇", "Téléchargements", () -> openExplorer(HOME.resolve("Downloads")));
        System.out.println("[GENIOS_DESKTOP] Composants créés; affichage de la fenêtre");
        System.out.flush();
        frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
        frame.setVisible(true);
        System.out.println("[GENIOS_DESKTOP] Swing interface visible");
        desktopReady = true;
        System.out.flush();
        Path wallpaperConfig = ROOT.resolve("Settings/wallpaper.path");
        try { if (Files.isRegularFile(wallpaperConfig)) desktop.setWallpaper(Paths.get(Files.readString(wallpaperConfig, StandardCharsets.UTF_8).trim())); } catch (Exception ignored) {}
        SwingUtilities.invokeLater(() -> {
            if (GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().isFullScreenSupported()) {
                frame.getGraphicsConfiguration().getDevice().setFullScreenWindow(frame);
            }
        });
        new javax.swing.Timer(1000, e -> updateClock()).start();
    }

    private JPanel buildTaskbar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(new Color(5, 8, 20, 245));
        bar.setBorder(new MatteBorder(1, 0, 0, 0, new Color(190, 60, 255, 150)));
        bar.setPreferredSize(new Dimension(10, 62));

        taskApps.setOpaque(false);
        taskApps.setBorder(new EmptyBorder(0, 10, 0, 0));
        bar.add(taskApps, BorderLayout.WEST);

        JPanel launcherSlot = new JPanel(new GridBagLayout());
        launcherSlot.setOpaque(false);
        LauncherButton launcher = new LauncherButton();
        launcher.setToolTipText("Ouvrir le lanceur GeniOS");
        launcher.addActionListener(e -> showLauncher());
        launcherSlot.add(launcher);
        bar.add(launcherSlot, BorderLayout.CENTER);

        clockLabel = new JLabel();
        clockLabel.setForeground(TEXT);
        clockLabel.setBorder(new EmptyBorder(0, 12, 0, 18));
        clockLabel.setFont(new Font("SansSerif", Font.BOLD, 12));
        clockLabel.setText(LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy  HH:mm")));
        bar.add(clockLabel, BorderLayout.EAST);
        return bar;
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
            clockLabel.setText(LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy  HH:mm")));
        }
    }

    private JButton button(String label) {
        JButton b = new JButton(label);
        b.setForeground(TEXT); b.setBackground(PANEL2); b.setFocusPainted(false);
        b.setBorder(new CompoundBorder(new LineBorder(new Color(56,189,248,90)), new EmptyBorder(6,10,6,10)));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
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
                g.setPaint(new GradientPaint(x, y, new Color(38, 55, 92), x + 58, y + 58, new Color(12, 20, 43)));
                g.fillRoundRect(x, y, 58, 58, 18, 18);
                g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 170));
                g.setStroke(new BasicStroke(1.7f)); g.drawRoundRect(x, y, 58, 58, 18, 18);
                g.setColor(accent); g.setFont(new Font("SansSerif", Font.BOLD, 27));
                FontMetrics fm = g.getFontMetrics();
                g.drawString(icon, (getWidth() - fm.stringWidth(icon)) / 2, 41);
                g.setFont(new Font("SansSerif", Font.PLAIN, 11));
                fm = g.getFontMetrics(); g.setColor(new Color(240, 246, 255));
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
                {"✦", "À propos", (Runnable) this::about}
        };

        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            grid.removeAll();
            String query = search.getText().trim().toLowerCase(Locale.ROOT);
            for (Object[] app : apps) {
                String name = (String) app[1];
                if (!query.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(query)) continue;
                JButton tile = new JButton("<html><div style='font-size:25px;color:#ed8cff'>"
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
        JLabel footer = new JLabel("GeniOS Nebula  •  Lanceur système");
        footer.setForeground(new Color(112, 126, 165));
        footer.setFont(new Font("SansSerif", Font.PLAIN, 10));
        shell.add(footer, BorderLayout.SOUTH);
        menu.add(shell);
        menu.setPopupSize(430, 390);
        int x = Math.max(8, (frame.getWidth() - 430) / 2);
        int y = Math.max(8, frame.getHeight() - 390 - 58);
        menu.show(frame, x, y);
        SwingUtilities.invokeLater(search::requestFocusInWindow);
    }

    private JInternalFrame createWindow(String id, String title, int width, int height) {
        JInternalFrame old = windows.get(id);
        if (old != null && old.isDisplayable()) {
            old.setVisible(true); try { old.setIcon(false); old.setSelected(true); } catch (Exception ignored) {}
            return old;
        }
        JInternalFrame w = new JInternalFrame(title, true, true, true, true);
        w.setSize(width,height);
        int offset = (windows.size()*28)%180;
        w.setLocation(95+offset,55+offset);
        w.getContentPane().setBackground(BG);
        w.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        w.addInternalFrameListener(new InternalFrameAdapter() {
            @Override public void internalFrameClosed(InternalFrameEvent e) { windows.remove(id); rebuildTaskApps(); }
        });
        windows.put(id,w);
        desktop.add(w, JLayeredPane.PALETTE_LAYER);
        w.setVisible(true);
        try { w.setSelected(true); } catch (Exception ignored) {}
        rebuildTaskApps();
        return w;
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

    private void openExplorer(Path initial) {
        Path start = safePath(initial) ? initial : HOME;
        JInternalFrame w = createWindow("explorer","Explorateur de fichiers",820,560);
        w.getContentPane().removeAll();
        ExplorerPanel explorer = new ExplorerPanel(start);
        w.add(explorer); w.revalidate(); w.repaint();
    }

    private final class ExplorerPanel extends JPanel {
        private Path current;
        private final JTextField location = new JTextField();
        private final DefaultListModel<Path> model = new DefaultListModel<>();
        private final JList<Path> list = new JList<>(model);
        private final JLabel status = new JLabel("Prêt");
        private final JComboBox<String> view = new JComboBox<>(new String[]{"Icônes","Liste"});
        private final JComboBox<String> category = new JComboBox<>(new String[]{"Tous les fichiers","Dossiers","Documents","Images","Audio","Vidéos","Applications .MDC","Autres"});
        private final List<Path> allEntries = new ArrayList<>();
        ExplorerPanel(Path start) {
            super(new BorderLayout(6,6)); setBackground(BG); setBorder(new EmptyBorder(8,8,8,8));
            JPanel top = new JPanel(new BorderLayout(6,0)); top.setOpaque(false);
            JPanel nav = new JPanel(new FlowLayout(FlowLayout.LEFT,4,0)); nav.setOpaque(false);
            JButton back=button("←"), up=button("↑"), home=button("⌂"), refresh=button("↻");
            nav.add(back);nav.add(up);nav.add(home);nav.add(refresh);
            location.setText(start.toString()); location.setBackground(PANEL); location.setForeground(TEXT); location.setCaretColor(CYAN);
            JPanel address=new JPanel(new BorderLayout(5,0));address.setOpaque(false);address.add(location,BorderLayout.CENTER);address.add(category,BorderLayout.EAST);
            top.add(nav,BorderLayout.WEST);top.add(address,BorderLayout.CENTER);top.add(view,BorderLayout.EAST);
            add(top,BorderLayout.NORTH);
            list.setBackground(PANEL);list.setForeground(TEXT);list.setSelectionBackground(new Color(2,132,199,130));list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
            list.setCellRenderer(new DefaultListCellRenderer(){public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean s,boolean f){super.getListCellRendererComponent(l,v,i,s,f);Path p=(Path)v;setText((Files.isDirectory(p)? "📁  ":"▤  ")+p.getFileName()+(Files.isDirectory(p)?"/":""));setBorder(new EmptyBorder(5,8,5,8));return this;}});
            add(new JScrollPane(list),BorderLayout.CENTER);
            JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT,5,0));bottom.setOpaque(false);
            JButton folder=button("+ Dossier"), file=button("+ Fichier"), rename=button("Renommer"), delete=button("Supprimer"), copy=button("Copier"), paste=button("Coller"), open=button("Ouvrir"), selectAll=button("Tout sélectionner");
            for(JButton b:List.of(folder,file,rename,delete,copy,paste,open,selectAll))bottom.add(b);
            bottom.add(status); add(bottom,BorderLayout.SOUTH);
            back.addActionListener(e->navigate(current==null?HOME:current.getParent()));up.addActionListener(e->navigate(current==null?HOME:current.getParent()));
            home.addActionListener(e->navigate(HOME));refresh.addActionListener(e->refresh());
            location.addActionListener(e->navigate(Paths.get(location.getText().trim())));
            folder.addActionListener(e->createEntry(true));file.addActionListener(e->createEntry(false));
            rename.addActionListener(e->renameSelected());delete.addActionListener(e->deleteSelected());
            copy.addActionListener(e->{clipboardPaths=new ArrayList<>(list.getSelectedValuesList());clipboardCut=false;status.setText(clipboardPaths.size()+" élément(s) copié(s)");});
            paste.addActionListener(e->paste());open.addActionListener(e->openSelected());selectAll.addActionListener(e->list.setSelectionInterval(0,Math.max(0,model.size()-1)));
            list.addMouseListener(new MouseAdapter(){public void mouseClicked(MouseEvent e){if(e.getClickCount()==2)openSelected();if(SwingUtilities.isRightMouseButton(e))context(e.getX(),e.getY());}});
            view.addActionListener(e->{list.setLayoutOrientation(view.getSelectedIndex()==0?JList.HORIZONTAL_WRAP:JList.VERTICAL);list.setVisibleRowCount(view.getSelectedIndex()==0?0:-1);});
            category.addActionListener(e->applyCategory());
            navigate(start);
        }
        private void navigate(Path p){if(p==null)return;try{Path q=p.toRealPath();if(!safePath(q)||!Files.isDirectory(q)){status.setText("Dossier inaccessible");return;}current=q;location.setText(q.toString());refresh();}catch(Exception ex){status.setText(ex.getMessage());}}
        private void refresh(){allEntries.clear();try(DirectoryStream<Path> ds=Files.newDirectoryStream(current)){for(Path p:ds)allEntries.add(p);allEntries.sort(Comparator.comparing((Path p)->!Files.isDirectory(p)).thenComparing(p->p.getFileName().toString().toLowerCase(Locale.ROOT)));applyCategory();}catch(Exception ex){status.setText("Erreur : "+ex.getMessage());}}
        private void applyCategory(){model.clear();String c=(String)category.getSelectedItem();for(Path p:allEntries){if(matchesCategory(p,c))model.addElement(p);}status.setText(model.size()+" élément(s) affiché(s) — "+current);}
        private boolean matchesCategory(Path p,String c){if(c==null||c.equals("Tous les fichiers"))return true;if(c.equals("Dossiers"))return Files.isDirectory(p);if(Files.isDirectory(p))return false;String n=p.getFileName().toString().toLowerCase(Locale.ROOT);if(c.equals("Documents"))return n.matches(".*\\.(pdf|txt|md|doc|docx|odt|rtf|csv|xls|xlsx|ppt|pptx)$");if(c.equals("Images"))return n.matches(".*\\.(png|jpg|jpeg|gif|bmp|webp|svg)$");if(c.equals("Audio"))return n.matches(".*\\.(mp3|wav|flac|ogg|m4a|aac|aiff|au)$");if(c.equals("Vidéos"))return n.matches(".*\\.(mp4|mkv|webm|avi|mov|mpeg|mpg)$");if(c.equals("Applications .MDC"))return n.endsWith(".mdc");return !n.matches(".*\\.(pdf|txt|md|doc|docx|odt|rtf|csv|xls|xlsx|ppt|pptx|png|jpg|jpeg|gif|bmp|webp|svg|mp3|wav|flac|ogg|m4a|aac|aiff|au|mp4|mkv|webm|avi|mov|mpeg|mpg|mdc)$");}
        private Path selected(){return list.getSelectedValue();}
        private void createEntry(boolean dir){String name=JOptionPane.showInputDialog(this,dir?"Nom du dossier :":"Nom du fichier :");if(name==null||name.isBlank())return;try{Path target=current.resolve(name).normalize();if(!target.getParent().equals(current))throw new IOException("Nom invalide");if(dir)Files.createDirectory(target);else Files.createFile(target);refresh();}catch(Exception ex){error(ex);}}
        private void renameSelected(){Path p=selected();if(p==null)return;String name=JOptionPane.showInputDialog(this,"Nouveau nom :",p.getFileName().toString());if(name==null||name.isBlank())return;try{if(name.contains("/")||name.indexOf((char)92)>=0||name.equals(".")||name.equals(".."))throw new IOException("Nom invalide");Path target=current.resolve(name).normalize();if(!target.getParent().equals(current))throw new IOException("Nom invalide");Files.move(p,target);refresh();}catch(Exception ex){error(ex);}}
        private void deleteSelected(){List<Path> chosen=list.getSelectedValuesList();if(chosen.isEmpty())return;if(JOptionPane.showConfirmDialog(this,"Supprimer "+chosen.size()+" élément(s) ?","Confirmation",JOptionPane.YES_NO_OPTION)!=JOptionPane.YES_OPTION)return;try{for(Path p:chosen)deleteTree(p);refresh();}catch(Exception ex){error(ex);}}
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
                    if(Files.isSymbolicLink(target))throw new IOException("Écrasement d'un lien symbolique interdit.");
                    if(source.equals(target))continue;
                    if(clipboardCut)Files.move(source,target);else copyTree(source,target);
                }
                clipboardPaths.clear();refresh();
            }catch(Exception ex){error(ex);}
        }
        private void openSelected(){Path p=selected();if(p==null)return;if(Files.isDirectory(p)){navigate(p);return;}openFile(p);}
        private void context(int x,int y){JPopupMenu m=new JPopupMenu();for(String a:List.of("Ouvrir","Copier","Couper","Renommer","Supprimer")){JMenuItem i=new JMenuItem(a);i.addActionListener(e->{switch(a){case "Ouvrir":openSelected();break;case "Copier":clipboardPaths=new ArrayList<>(list.getSelectedValuesList());clipboardCut=false;break;case "Couper":clipboardPaths=new ArrayList<>(list.getSelectedValuesList());clipboardCut=true;break;case "Renommer":renameSelected();break;case "Supprimer":deleteSelected();break;}});m.add(i);}m.show(list,x,y);}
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
            Desktop.getDesktop().open(p.toFile());
        } catch(Exception ex){error(ex);}
    }

    private boolean isMediaFile(Path file,String name) {
        String mime;
        try { mime=Files.probeContentType(file); } catch(Exception ignored) { mime=null; }
        if(mime!=null&&(mime.startsWith("audio/")||mime.startsWith("video/"))) return true;
        return name.matches(".*\\.(mp3|mp2|mp1|wav|wave|flac|ogg|oga|opus|m4a|m4b|m4p|aac|ac3|eac3|dts|aiff|aif|au|mid|midi|wma|amr|ape|wv|mpc|tta|mp4|m4v|mkv|webm|avi|mov|qt|wmv|flv|f4v|mpeg|mpg|mpe|m2v|m4v|3gp|3g2|ts|m2ts|mts|vob|ogv|divx|asf|rm|rmvb|dv|y4m)$");
    }

    private void openMedia(Path file) throws Exception {
        Path log=ROOT.resolve("Cache/media-player.log");
        Files.createDirectories(log.getParent());
        ProcessBuilder media=new ProcessBuilder("mpv","--force-window=yes","--keep-open=yes","--",""+file.toAbsolutePath());
        media.redirectErrorStream(true);
        media.redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile()));
        try { media.start(); }
        catch(IOException ex) { throw new IOException("Le lecteur multimédia MPV n'est pas installé ou n'a pas pu démarrer.",ex); }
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

    private void openSettings() {
        JInternalFrame w=createWindow("settings","Paramètres GeniOS",650,500);
        JPanel p=appPanel();JTabbedPane tabs=new JTabbedPane();
        JPanel system=new JPanel(new GridLayout(0,1,8,8));system.setBackground(BG);
        system.add(info("Système","GeniOS Nebula — environnement natif Java"));
        system.add(info("Runtime","Java : "+System.getProperty("java.version")));
        system.add(info("Architecture",System.getProperty("os.arch")+" / "+System.getProperty("os.name")));
        system.add(info("Mémoire",Runtime.getRuntime().maxMemory()/1024/1024+" Mo maximum pour le processus"));
        JPanel storage=new JPanel(new GridLayout(0,1,8,8));storage.setBackground(BG);
        for(File root:File.listRoots())storage.add(info(root.getAbsolutePath(),formatSize(root.getTotalSpace())+" total — "+formatSize(root.getUsableSpace())+" disponible"));
        JButton wallpaper=button("Choisir un fond d'écran");wallpaper.addActionListener(e->{JFileChooser fc=new JFileChooser();fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Images","png","jpg","jpeg","gif","bmp"));if(fc.showOpenDialog(w)==JFileChooser.APPROVE_OPTION){try{Path selected=fc.getSelectedFile().toPath().toRealPath();desktop.setWallpaper(selected);Files.createDirectories(ROOT.resolve("Settings"));Files.writeString(ROOT.resolve("Settings/wallpaper.path"),selected.toString(),StandardCharsets.UTF_8);}catch(Exception ex){error(ex);}}});
        system.add(wallpaper);
        tabs.addTab("Système",new JScrollPane(system));tabs.addTab("Stockage",new JScrollPane(storage));p.add(tabs);w.add(p);
    }
    private JPanel info(String title,String value){JPanel p=new JPanel(new BorderLayout());p.setBackground(PANEL);p.setBorder(new CompoundBorder(new LineBorder(new Color(56,189,248,60)),new EmptyBorder(10,12,10,12)));JLabel a=new JLabel(title);a.setForeground(CYAN);JLabel b=new JLabel(value);b.setForeground(TEXT);p.add(a,BorderLayout.NORTH);p.add(b,BorderLayout.CENTER);return p;}
    private void about(){JOptionPane.showMessageDialog(frame,"GeniOS Nebula\nBureau natif Java\nApplications natives + paquets .MDC\n\nLe noyau et les pilotes restent fournis par Linux.","À propos",JOptionPane.INFORMATION_MESSAGE);}

    private boolean safePath(Path p) {
        Path n=p.toAbsolutePath().normalize();
        return n.startsWith(HOME.toAbsolutePath().normalize()) || n.startsWith(Paths.get("/mnt/storage")) ||
               n.startsWith(Paths.get("/media"));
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
    private static void copyTree(Path src,Path dst)throws IOException{if(Files.isDirectory(src)){Files.walkFileTree(src,new SimpleFileVisitor<>(){public FileVisitResult preVisitDirectory(Path d,BasicFileAttributes a)throws IOException{Files.createDirectories(dst.resolve(src.relativize(d)));return FileVisitResult.CONTINUE;}public FileVisitResult visitFile(Path f,BasicFileAttributes a)throws IOException{Files.copy(f,dst.resolve(src.relativize(f)),StandardCopyOption.REPLACE_EXISTING);return FileVisitResult.CONTINUE;}});}else Files.copy(src,dst,StandardCopyOption.REPLACE_EXISTING);}
    private static String formatSize(long n){if(n<1024)return n+" B";double v=n;String[] u={"B","KB","MB","GB","TB"};int i=0;while(v>=1024&&i<u.length-1){v/=1024;i++;}return new DecimalFormat("0.0").format(v)+" "+u[i];}
}