package genios.desktop;

import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Right-edge notification launcher and animated Nebula quick-settings panel. */
final class QuickSettingsPanel {
    private static final Color BG = new Color(5, 10, 20, 248);
    private static final Color CARD = new Color(15, 31, 52);
    private static final Color CYAN = new Color(56, 189, 248);
    private static final Color TEXT = new Color(230, 242, 255);
    private static final Color MUTED = new Color(145, 170, 195);
    private static final int PANEL_W = 350, PANEL_H = 470;
    private final JDesktopPane desktop;
    private final JFrame owner;
    private final JButton launcher;
    private JInternalFrame panel;
    private javax.swing.Timer animation;
    private boolean opening;
    private final Map<String,JButton> toggles = new LinkedHashMap<>();
    private JLabel status;
    private JLabel dateTime;
    private JLabel batteryStatus;
    private javax.swing.Timer clockRefresh;
    private int currentPanelW = PANEL_W, currentPanelH = PANEL_H;

    private QuickSettingsPanel(JDesktopPane desktop, JFrame owner) {
        this.desktop = desktop;
        this.owner = owner;
        launcher = new JButton();
        launcher.setFocusable(false);
        launcher.setToolTipText("Notifications");
        launcher.setBorder(new CompoundBorder(new LineBorder(new Color(56,189,248,150),1,true),
                new EmptyBorder(5,5,5,5)));
        launcher.setBackground(new Color(8,20,37,225));
        launcher.setOpaque(true);
        launcher.setContentAreaFilled(true);
        launcher.setHorizontalAlignment(SwingConstants.CENTER);
        launcher.setVerticalAlignment(SwingConstants.CENTER);
        launcher.setMargin(new Insets(4,4,4,4));
        launcher.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        launcher.setIcon(loadIcon());
        if (launcher.getIcon() == null) {
            System.err.println("[NOTIFICATIONS] notification.png introuvable ou illisible; icône de secours activée");
        } else {
            launcher.setText("");
            System.out.println("[NOTIFICATIONS] Icône notification.png chargée");
        }
        if (launcher.getIcon() == null) {
            launcher.setText("☷");
            launcher.setFont(new Font("Dialog",Font.BOLD,25));
            launcher.setForeground(CYAN);
        }
        launcher.addActionListener(e -> togglePanel());
        // Close the flyout when a press occurs outside it; clicks inside and on
        // the launcher itself are left untouched.
        Toolkit.getDefaultToolkit().addAWTEventListener(event -> {
            if (!(event instanceof MouseEvent mouse) || mouse.getID() != MouseEvent.MOUSE_PRESSED) return;
            JInternalFrame opened = panel;
            if (opened == null || !opened.isVisible()) return;
            Object source = mouse.getSource();
            if (!(source instanceof Component component)) return;
            if (component == launcher || SwingUtilities.isDescendingFrom(component, launcher)) return;
            if (component == opened || SwingUtilities.isDescendingFrom(component, opened)) return;
            animate(false);
        }, AWTEvent.MOUSE_EVENT_MASK);
        desktop.add(launcher, JLayeredPane.DRAG_LAYER);
        desktop.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent e) { positionLauncher(); }
        });
        positionLauncher();
    }

    static void install(JDesktopPane desktop, JFrame owner) {
        if (desktop == null || owner == null) return;
        new QuickSettingsPanel(desktop, owner);
    }

    private Icon loadIcon() {
        Path root=Paths.get("/usr/share/genios/icons");
        List<Path> candidates=Arrays.asList(
                root.resolve("notification.png"),
                root.resolve("notification.PNG"),
                root.resolve("notification/notification.png"),
                root.resolve("notification0.png"),
                root.resolve("notification0.PNG"));
        for(Path p:candidates) {
            if(Files.isRegularFile(p)) {
                try {
                    BufferedImage decoded=javax.imageio.ImageIO.read(p.toFile());
                    if(decoded==null || decoded.getWidth()<=0 || decoded.getHeight()<=0) continue;
                    return new ImageIcon(decoded.getScaledInstance(30,30,Image.SCALE_SMOOTH));
                } catch(Exception ignored) { }
            }
        }
        // Folder.zip can contain nested folders; match the exact requested filename.
        try(java.util.stream.Stream<Path> files=Files.walk(root,6)) {
            Optional<Path> found=files.filter(Files::isRegularFile)
                    .filter(p->p.getFileName().toString().equalsIgnoreCase("notification.png"))
                    .findFirst();
            if(found.isEmpty()) {
                try(java.util.stream.Stream<Path> retry=Files.walk(root,6)) {
                    found=retry.filter(Files::isRegularFile)
                            .filter(p->p.getFileName().toString().equalsIgnoreCase("notification0.png"))
                            .findFirst();
                }
            }
            if(found.isPresent()) {
                BufferedImage decoded=javax.imageio.ImageIO.read(found.get().toFile());
                if(decoded!=null && decoded.getWidth()>0 && decoded.getHeight()>0) {
                    return new ImageIcon(decoded.getScaledInstance(30,30,Image.SCALE_SMOOTH));
                }
            }
        } catch(Exception ignored) { }
        return null;
    }

    private void positionLauncher() {
        int screenW=Math.max(1,desktop.getWidth());
        int screenH=Math.max(1,desktop.getHeight());
        // Scale the notification control with the usable display size.
        int size=Math.max(40,Math.min(56,Math.round(Math.min(screenW,screenH)/17.0f)));
        int margin=Math.max(8,Math.round(screenW*0.018f));
        // Keep the notification launcher on the left edge, as requested.
        launcher.setBounds(margin, Math.max(8,(screenH-size)/2),size,size);
        launcher.setVisible(true);
        desktop.setLayer(launcher,JLayeredPane.DRAG_LAYER);
        launcher.revalidate();
        launcher.repaint();
    }

    private void togglePanel() {
        if (panel != null && panel.isVisible()) {
            if (animation != null) animation.stop();
            animate(false);
        } else {
            buildPanel();
            animate(true);
        }
    }

    private void buildPanel() {
        panel = new JInternalFrame();
        panel.setBorder(new LineBorder(new Color(56,189,248,180),1,true));
        panel.setLayout(new BorderLayout());
        panel.setOpaque(false);
        panel.setFocusable(false);
        panel.setVisible(true);
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body,BoxLayout.Y_AXIS));
        body.setBackground(BG);
        body.setBorder(new EmptyBorder(18,18,16,18));

        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        JLabel title = new JLabel("Notifications");
        title.setForeground(TEXT);
        title.setFont(new Font("Dialog",Font.BOLD,19));
        JButton close = new JButton("×");
        close.setForeground(CYAN); close.setBackground(CARD);
        close.setBorder(new EmptyBorder(2,10,2,10)); close.setFocusable(false);
        close.addActionListener(e -> animate(false));
        heading.add(title,BorderLayout.WEST); heading.add(close,BorderLayout.EAST);
        body.add(heading);
        body.add(Box.createVerticalStrut(5));
        status = new JLabel("État des périphériques…");
        status.setForeground(MUTED); status.setFont(new Font("Dialog",Font.PLAIN,11));
        body.add(status);
        body.add(Box.createVerticalStrut(7));
        dateTime = new JLabel();
        dateTime.setForeground(TEXT);
        dateTime.setFont(new Font("Dialog",Font.BOLD,13));
        body.add(dateTime);
        batteryStatus = new JLabel();
        batteryStatus.setForeground(MUTED);
        batteryStatus.setFont(new Font("Dialog",Font.PLAIN,11));
        body.add(batteryStatus);
        body.add(Box.createVerticalStrut(14));

        JPanel grid = new JPanel(new GridLayout(3,2,9,9));
        grid.setOpaque(false);
        addToggle(grid,"wifi","Wi-Fi","⌁");
        addToggle(grid,"hotspot","Point d’accès","◉");
        addToggle(grid,"bluetooth","Bluetooth","ᛒ");
        addToggle(grid,"airplane","Mode avion","✈");
        addToggle(grid,"gpu","Optimisation GPU","▦");
        addToggle(grid,"dnd","Ne pas déranger","◌");
        body.add(grid);
        body.add(Box.createVerticalStrut(20));
        body.add(sliderRow("Luminosité", 70, value -> setBrightness(value)));
        body.add(Box.createVerticalStrut(15));
        body.add(sliderRow("Volume", 55, value -> runAsync("pactl","set-sink-volume","@DEFAULT_SINK@",value+"%")));
        body.add(Box.createVerticalStrut(12));
        JLabel hint = new JLabel("<html><div style='width:285px'>Les commandes sont appliquées au système Linux. "
                +"Un réglage peut rester indisponible si le pilote ou le service matériel n’est pas présent.</div></html>");
        hint.setForeground(MUTED); hint.setFont(new Font("Dialog",Font.PLAIN,10));
        body.add(hint);

        currentPanelW = Math.min(PANEL_W, Math.max(260, desktop.getWidth()-launcher.getWidth()-24));
        currentPanelH = Math.min(PANEL_H, Math.max(260, desktop.getHeight()-16));
        panel.setContentPane(new JScrollPane(body,ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER));
        panel.getContentPane().setBackground(BG);
        panel.setSize(currentPanelW,currentPanelH);
        desktop.add(panel,JLayeredPane.POPUP_LAYER);
        positionLauncher();
        refreshStates();
        if(clockRefresh!=null) clockRefresh.stop();
        clockRefresh=new javax.swing.Timer(30000,e->refreshStates());
        clockRefresh.start();
    }

    private void addToggle(JPanel grid,String key,String label,String symbol) {
        JButton button = new JButton("<html><div style='font-size:19px'>"+symbol+
                "</div><div style='font-size:12px'>"+label+"</div></html>");
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setVerticalAlignment(SwingConstants.CENTER);
        button.setForeground(TEXT); button.setBackground(CARD); button.setOpaque(true);
        button.setBorder(new CompoundBorder(new LineBorder(new Color(56,189,248,55),1,true),
                new EmptyBorder(8,10,8,8)));
        button.setFocusable(false);
        button.addActionListener(e -> toggleFeature(key));
        toggles.put(key,button); grid.add(button);
    }

    private JPanel sliderRow(String name,int initial,java.util.function.IntConsumer change) {
        JPanel row = new JPanel(new BorderLayout(5,4)); row.setOpaque(false);
        JLabel label = new JLabel(name); label.setForeground(TEXT);
        JSlider slider = new JSlider(0,100,initial);
        slider.setOpaque(false); slider.setForeground(CYAN);
        slider.addChangeListener(e -> { if (!slider.getValueIsAdjusting()) change.accept(slider.getValue()); });
        row.add(label,BorderLayout.NORTH); row.add(slider,BorderLayout.CENTER);
        return row;
    }

    private void toggleFeature(String key) {
        switch(key) {
            case "wifi" -> runAsync("nmcli","radio","wifi",isWifiOn()?"off":"on");
            case "bluetooth" -> runAsync("bluetoothctl","power",isBluetoothOn()?"off":"on");
            case "airplane" -> {
                boolean blocked = isRfkillBlocked();
                runAsync("rfkill",blocked?"unblock":"block","wifi");
                runAsync("rfkill",blocked?"unblock":"block","bluetooth");
            }
            case "hotspot" -> {
                if (isHotspotOn()) runAsync("nmcli","connection","down","Hotspot");
                else runAsync("nmcli","connection","up","Hotspot");
            }
            case "gpu" -> cycleGpuMode();
            case "dnd" -> toggleDoNotDisturb();
        }
        javax.swing.Timer refresh = new javax.swing.Timer(900,e -> refreshStates());
        refresh.setRepeats(false); refresh.start();
    }

    private void refreshStates() {
        if (panel == null || !panel.isVisible()) return;
        setToggle("wifi",isWifiOn());
        setToggle("bluetooth",isBluetoothOn());
        setToggle("airplane",isRfkillBlocked());
        boolean hotspot = isHotspotOn();
        setToggle("hotspot",hotspot);
        String mode=gpuMode();
        setToggle("gpu",!"off".equals(mode));
        setToggle("dnd",isDoNotDisturbEnabled());
        if(dateTime!=null) dateTime.setText(java.time.ZonedDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM  •  HH:mm",Locale.getDefault())));
        if(batteryStatus!=null) batteryStatus.setText(readBatteryStatus());
        JButton gpuButton=toggles.get("gpu");
        if(gpuButton!=null)gpuButton.setText("<html><div style='font-size:19px'>▦</div><div style='font-size:12px'>GPU : "+modeLabel(mode)+"</div></html>");
        if (status != null) status.setText("Wi-Fi "+(isWifiOn()?"actif":"inactif")
                +"  •  Bluetooth "+(isBluetoothOn()?"actif":"inactif")
                +"  •  GPU "+modeLabel(mode)
                +"  •  NPD "+(isDoNotDisturbEnabled()?"actif":"inactif"));
    }


    private Path doNotDisturbPath() {
        return Paths.get(System.getenv().getOrDefault("HOME","/opt/genios/Users"))
                .resolve(".config/genios/do-not-disturb");
    }

    private boolean isDoNotDisturbEnabled() {
        String paused=output("dunstctl","is-paused").trim();
        if("true".equalsIgnoreCase(paused)) return true;
        if("false".equalsIgnoreCase(paused)) return false;
        try { return Files.isRegularFile(doNotDisturbPath())
                && "true".equalsIgnoreCase(Files.readString(doNotDisturbPath()).trim()); }
        catch(Exception ignored) { return false; }
    }

    private void toggleDoNotDisturb() {
        boolean enable=!isDoNotDisturbEnabled();
        try {
            Path state=doNotDisturbPath();
            Files.createDirectories(state.getParent());
            Files.writeString(state,Boolean.toString(enable),StandardCharsets.UTF_8);
        } catch(Exception ex) {
            if(status!=null) status.setText("Impossible d’enregistrer le réglage : "+ex.getMessage());
            return;
        }
        Thread worker=new Thread(() -> {
            String message;
            try {
                Process p=new ProcessBuilder("dunstctl","set-paused",Boolean.toString(enable))
                        .redirectErrorStream(true).start();
                if(!p.waitFor(3,TimeUnit.SECONDS) || p.exitValue()!=0)
                    message="État Ne pas déranger enregistré; daemon de notifications non disponible";
                else message=enable?"Ne pas déranger activé":"Ne pas déranger désactivé";
            } catch(Exception ex) {
                message="État Ne pas déranger enregistré; dunstctl indisponible";
            }
            final String result=message;
            SwingUtilities.invokeLater(() -> { if(status!=null)status.setText(result); refreshStates(); });
        },"GeniOS-DND");
        worker.setDaemon(true); worker.start();
    }

    private String readBatteryStatus() {
        Path root=Paths.get("/sys/class/power_supply");
        if(!Files.isDirectory(root)) return "Batterie : information indisponible";
        try(java.util.stream.Stream<Path> entries=Files.list(root)) {
            for(Path p:(Iterable<Path>)entries::iterator) {
                String type=Files.isRegularFile(p.resolve("type"))?Files.readString(p.resolve("type")).trim():"";
                if(!"Battery".equalsIgnoreCase(type)) continue;
                String capacity=Files.isRegularFile(p.resolve("capacity"))?Files.readString(p.resolve("capacity")).trim():"?";
                String state=Files.isRegularFile(p.resolve("status"))?Files.readString(p.resolve("status")).trim():"";
                return "Batterie : "+capacity+"%"+(state.isEmpty()?"":"  •  "+state);
            }
        } catch(Exception ignored) { }
        return "Batterie : appareil sans batterie détectée";
    }

    private void setToggle(String key,boolean active) {
        JButton b=toggles.get(key); if(b==null)return;
        b.setBackground(active?new Color(10,72,100):CARD);
        b.setBorder(new CompoundBorder(new LineBorder(active?CYAN:new Color(56,189,248,55),active?2:1,true),
                new EmptyBorder(8,10,8,8)));
    }

    private Path gpuConfigPath() {
        return Paths.get(System.getenv().getOrDefault("HOME","/opt/genios/Users"))
                .resolve(".config/genios/gpu-performance.properties");
    }
    private String gpuMode() {
        Properties properties=new Properties();
        Path config=gpuConfigPath();
        try {
            if(Files.isRegularFile(config))try(java.io.InputStream in=Files.newInputStream(config)){properties.load(in);}
            String mode=properties.getProperty("mode");
            if(mode==null) return Boolean.parseBoolean(properties.getProperty("enabled","true"))?"auto":"off";
            return mode.toLowerCase(Locale.ROOT);
        } catch(Exception ignored) { return "auto"; }
    }
    private String modeLabel(String mode) {
        switch(mode) {
            case "performance": return "Performance";
            case "balanced": return "Équilibré";
            case "economy": return "Économie";
            case "off": return "Désactivé";
            default: return "Auto";
        }
    }
    private void cycleGpuMode() {
        String[] modes={"auto","performance","balanced","economy","off"};
        String current=gpuMode();int index=0;
        for(int i=0;i<modes.length;i++)if(modes[i].equals(current)){index=i;break;}
        setGpuMode(modes[(index+1)%modes.length]);
    }
    private void setGpuMode(String mode) {
        Thread t=new Thread(() -> {
            try {
                Properties properties=new Properties();
                Path config=gpuConfigPath();
                if(Files.isRegularFile(config))try(java.io.InputStream in=Files.newInputStream(config)){properties.load(in);}
                properties.setProperty("mode",mode);
                properties.setProperty("enabled",Boolean.toString(!"off".equals(mode)));
                Files.createDirectories(config.getParent());
                try(java.io.OutputStream out=Files.newOutputStream(config)){properties.store(out,"GeniOS adaptive GPU performance preferences");}
            } catch(Exception ignored) { }
            SwingUtilities.invokeLater(this::refreshStates);
        },"GeniOS-GPU-Mode");
        t.setDaemon(true);t.start();
    }

    private boolean isWifiOn() {
        String s=output("nmcli","-t","-f","WIFI","general");
        return s.toLowerCase(Locale.ROOT).contains("enabled");
    }
    private boolean isBluetoothOn() {
        return output("bluetoothctl","show").contains("Powered: yes");
    }
    private boolean isRfkillBlocked() {
        String s=output("rfkill","list");
        return s.contains("Soft blocked: yes");
    }
    private boolean isHotspotOn() {
        return output("nmcli","-t","-f","NAME","connection","show","--active")
                .lines().anyMatch(line -> line.equals("Hotspot"));
    }

    private void setBrightness(int value) {
        runAsync("sh","-c","if command -v brightnessctl >/dev/null 2>&1; then brightnessctl set "+value+
                "%; else for f in /sys/class/backlight/*/brightness; do [ -w \"$f\" ] || continue; "
                +"m=\"$(cat \"$(dirname \"$f\")/max_brightness\")\"; echo $((m*"+value+"/100)) > \"$f\"; done; fi");
    }

    private String output(String... command) {
        try {
            Process p=new ProcessBuilder(command).redirectErrorStream(true).start();
            if(!p.waitFor(1200,TimeUnit.MILLISECONDS)){p.destroyForcibly();return "";}
            return new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
        } catch(Exception ex) { return ""; }
    }
    private void runAsync(String... command) {
        Thread t=new Thread(() -> {
            String result="Commande exécutée";
            try {
                Process p=new ProcessBuilder(command).redirectErrorStream(true).start();
                if(!p.waitFor(4,TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                    result="Le service ne répond pas";
                } else if(p.exitValue()!=0) {
                    String detail=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8).trim();
                    result=detail.isEmpty()?"Action refusée (code "+p.exitValue()+")":detail;
                }
            } catch(Exception ex) {
                result="Service indisponible : "+ex.getMessage();
            }
            final String message=result;
            SwingUtilities.invokeLater(() -> {
                if(status!=null) status.setText(message);
                refreshStates();
            });
        },"GeniOS-QuickSettings");
        t.setDaemon(true); t.start();
    }

    private void animate(boolean show) {
        if (panel == null) return;
        if (animation != null) animation.stop();
        opening=show;
        positionLauncher();
        int width=Math.min(currentPanelW,Math.max(1,desktop.getWidth()-16));
        int height=Math.min(currentPanelH,Math.max(1,desktop.getHeight()-16));
        int targetX=Math.min(desktop.getWidth()-width-8,launcher.getX()+launcher.getWidth()+8);
        int targetY=Math.max(8,Math.min(desktop.getHeight()-height-8,
                launcher.getY()+launcher.getHeight()/2-height/2));
        final int hiddenX=Math.max(0,launcher.getX()-width-8);
        final int startX=show?hiddenX:targetX;
        final int endX=show?targetX:hiddenX;
        final int startW=show?0:width, endW=show?width:0;
        final int startY=targetY;
        if(show) { panel.setBounds(startX,startY,1,height); panel.setVisible(true); panel.moveToFront(); }
        final long started=System.nanoTime();
        animation=new javax.swing.Timer(15,null);
        animation.addActionListener(e -> {
            float t=Math.min(1f,(System.nanoTime()-started)/190_000_000f);
            float eased=1f-(float)Math.pow(1f-t,3);
            int x=Math.round(startX+(endX-startX)*eased);
            int w=Math.max(1,Math.round(startW+(endW-startW)*eased));
            panel.setBounds(x,startY,w,height);
            if(t>=1f) {
                animation.stop();
                if(!opening) {
                    panel.setVisible(false); desktop.remove(panel); panel=null;
                    if(clockRefresh!=null) { clockRefresh.stop(); clockRefresh=null; }
                }
                else { panel.setBounds(targetX,targetY,width,height); refreshStates(); }
            }
        });
        animation.start();
    }
}
