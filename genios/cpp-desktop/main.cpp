#include <QApplication>
#include <QClipboard>
#include <QMimeData>
#include <QMainWindow>
#include <QWidget>
#include <QPainter>
#include <QPainterPath>
#include <QHBoxLayout>
#include <QVBoxLayout>
#include <QGridLayout>
#include <QPushButton>
#include <QToolButton>
#include <QLabel>
#include <QMenu>
#include <QFileDialog>
#include <QFileSystemModel>
#include <QFileIconProvider>
#include <QTreeView>
#include <QListView>
#include <QDialog>
#include <QScrollArea>
#include <QShortcut>
#include <QKeySequence>
#include <QKeyEvent>
#include <QProcess>
#include <QDir>
#include <QStandardPaths>
#include <QDateTime>
#include <QElapsedTimer>
#include <QTimer>
#include <QMessageBox>
#include <QDesktopServices>
#include <QUrl>
#include <QScreen>
#include <QPixmap>
#include <QFileInfo>
#include <QFile>
#include <QIcon>
#include <QFrame>
#include <QSizePolicy>
#include <QStorageInfo>
#include <QCheckBox>
#include <QLineEdit>
#include <QFormLayout>
#include <QListWidget>
#include <QComboBox>
#include <QPlainTextEdit>
#include <QTextBrowser>
#include <QSlider>
#include <QFontComboBox>
#include <QDirIterator>
#include <QDateTime>
#include <QMimeDatabase>
#include <QFileInfoList>
#include <QStandardItemModel>
#include <QStandardItem>
#include <QInputDialog>
#include <QCloseEvent>
#include <QScrollBar>
#include <QStatusBar>
#include <QMenuBar>
#include <QAction>
#include <QByteArray>
#include <QRegularExpression>
#include <QDebug>
#include <QResizeEvent>
#include <QSignalBlocker>
#include <QCursor>
#include <QFileInfo>
#include <functional>

static const QString ICONS="/usr/share/genios/icons";
static const QString WALLPAPERS="/usr/share/genios/wallpapers";
static const QString ROOT="/opt/genios";
static const QString HOME=ROOT+"/Users";
static const QString APPS=ROOT+"/Applications";
static double gUiScale=1.0;
static bool gAutoUiScale=true;
static double automaticUiScale(const QSize &size){
    if(size.isEmpty())return 1.0;
    const double fit=qMin(size.width()/1280.0,size.height()/720.0);
    return qBound(0.50,qMin(1.0,fit),1.0);
}
static QString settingPath(const QString &name){return ROOT+"/Settings/"+name;}
static QString readSetting(const QString &name,const QString &fallback={}) {
    QFile f(settingPath(name)); if(!f.open(QIODevice::ReadOnly|QIODevice::Text)) return fallback;
    return QString::fromUtf8(f.readAll()).trimmed();
}
static bool writeSetting(const QString &name,const QString &value) {
    QDir().mkpath(ROOT+"/Settings"); QFile f(settingPath(name));
    if(!f.open(QIODevice::WriteOnly|QIODevice::Text|QIODevice::Truncate)) return false;
    return f.write(value.toUtf8())>=0;
}
static QString humanSize(qint64 n) {
    const QStringList units={"o","Ko","Mo","Go","To"}; double v=n; int i=0;
    while(v>=1024.0 && i<units.size()-1){v/=1024.0;++i;}
    return QString::number(v,'f',i?1:0)+" "+units[i];
}
static QString iconPath(const QString &key) {
    static const QMap<QString,QString> map={
        {"files","folder.png"},{"explorer","folder.png"},{"browser","browser.png"},{"apps","appmanager.png"},
        {"documents","document.png"},{"downloads","download.png"},{"images","photo.png"},
        {"music","music.png"},{"videos","video.png"},{"settings","settings.png"},
        {"terminal","terminal.png"},{"calculator","calcul.png"},{"camera","camera.png"},
        {"wifi","wifi.png"},{"bluetooth","bluetooh.png"},{"power","power-on.png"},
        {"notifications","notification.png"},{"mdc","mdc.png"},{"computer","computer.png"},
        {"android","android.png"},{"apk","apk.png"},{"installer","installer.png"},{"trash","garbage.png"}
    };
    const QString file=map.value(key);
    return file.isEmpty()?QString():ICONS+"/"+file;
}
static QIcon appIcon(const QString &key) {const QString p=iconPath(key);return (!p.isEmpty()&&QFileInfo(p).isFile())?QIcon(p):QIcon();}

class GeniOSFileIconProvider final : public QFileIconProvider {
public:
    QIcon icon(const QFileInfo &info) const override {
        if (info.isDir()) return appIcon("files");
        const QString ext=info.suffix().toLower();
        if (ext=="mdc") return appIcon("mdc");
        if (ext=="apk") return appIcon("apk");
        if (QStringList{"deb","appimage","run","sh"}.contains(ext)) return appIcon("installer");
        if (QStringList{"txt","md","log","csv","json","xml","html","htm","css","js","py","c","cpp","h","ini","conf","cfg","yaml","yml","toml","properties","pdf","doc","docx","odt","xls","xlsx","ppt","pptx"}.contains(ext)) return appIcon("documents");
        if (QStringList{"png","jpg","jpeg","bmp","gif","webp","svg"}.contains(ext)) return appIcon("images");
        if (QStringList{"mp3","wav","ogg","flac","m4a","aac","opus","wma"}.contains(ext)) return appIcon("music");
        if (QStringList{"mp4","mkv","avi","webm","mov","ogv","mpeg","mpg","m4v","3gp"}.contains(ext)) return appIcon("videos");
        if (QStringList{"zip","7z","rar","tar","gz","bz2","xz"}.contains(ext)) return appIcon("downloads");
        return QFileIconProvider::icon(info);
    }
};

class DomeSurface final : public QWidget {
public: using QWidget::QWidget;
protected: void paintEvent(QPaintEvent*) override { QPainter p(this); p.setRenderHint(QPainter::Antialiasing); QPainterPath shape; const qreal w=width(),h=height(); shape.moveTo(2,h); shape.lineTo(2,h*0.52); shape.cubicTo(w*0.02,h*0.18,w*0.28,2,w*0.5,2); shape.cubicTo(w*0.72,2,w*0.98,h*0.18,w-2,h*0.52); shape.lineTo(w-2,h); shape.closeSubpath(); QLinearGradient g(0,0,0,h); g.setColorAt(0,QColor(12,28,52,250)); g.setColorAt(1,QColor(2,7,18,252)); p.fillPath(shape,g); p.setPen(QPen(QColor(56,189,248,210),2)); p.drawPath(shape); }
};

class WallpaperSurface final : public QWidget {
    QPixmap image;
public: using QWidget::QWidget; void setImage(const QPixmap &p){image=p;update();}
protected: void paintEvent(QPaintEvent*) override { QPainter p(this); p.fillRect(rect(),QColor("#050a16")); if(!image.isNull()&&!rect().isEmpty()){QPixmap scaled=image.scaled(size(),Qt::KeepAspectRatioByExpanding,Qt::SmoothTransformation);p.drawPixmap((width()-scaled.width())/2,(height()-scaled.height())/2,scaled);} }
};

class HalfDomeButton final : public QToolButton {
public:
    explicit HalfDomeButton(QWidget *parent=nullptr):QToolButton(parent){
        setToolTip("Ouvrir le menu demi-cercle GeniOS");setCursor(Qt::PointingHandCursor);
        setFixedSize(86,48);setAutoRaise(true);
    }
protected:
    void paintEvent(QPaintEvent*) override {
        QPainter p(this);p.setRenderHint(QPainter::Antialiasing);
        QPainterPath dome; dome.moveTo(2,47);dome.cubicTo(2,10,22,2,43,2);
        dome.cubicTo(64,2,84,10,84,47);dome.closeSubpath();
        QLinearGradient grad(0,0,0,48);grad.setColorAt(0,QColor("#132b49"));grad.setColorAt(1,QColor("#030812"));
        p.fillPath(dome,grad);p.setPen(QPen(QColor("#38bdf8"),1.8));p.drawPath(dome);
        p.setPen(QPen(QColor(150,235,255,100),1));p.drawArc(15,9,56,52,15*16,150*16);
        QPixmap icon(iconPath("demi")); if(icon.isNull())icon.load(ICONS+"/demi_cercle.png");
        if(!icon.isNull())p.drawPixmap(QRect(29,10,28,27),icon);
        else {p.setPen(Qt::white);p.setFont(QFont("Sans",18,QFont::Bold));p.drawText(rect(),Qt::AlignCenter,"✦");}
    }
};

class NebulaDesktop final : public QMainWindow {
    Q_OBJECT
public:
    explicit NebulaDesktop(QWidget *parent=nullptr):QMainWindow(parent) {
        setWindowTitle("GeniOS Nebula");setWindowFlags(Qt::FramelessWindowHint);
        setStyleSheet("QWidget{color:#e6f2ff;font-family:'DejaVu Sans';} QPushButton,QToolButton{background:#10213a;border:1px solid #24506c;border-radius:10px;padding:7px;color:#e6f2ff;} QPushButton:hover,QToolButton:hover{background:#173553;border-color:#38bdf8;} QDialog{background:#07101e;} QLineEdit,QPlainTextEdit,QTextBrowser,QListView,QTreeView,QListWidget,QComboBox{background:#0b1728;color:#e6f2ff;border:1px solid #1b3b58;border-radius:8px;padding:6px;} QScrollBar:vertical{width:9px;background:#07101e;} QScrollBar::handle:vertical{background:#24506c;border-radius:4px;} QScrollBar:horizontal{height:9px;background:#07101e;} QScrollBar::handle:horizontal{background:#24506c;border-radius:4px;}");
        auto *root=new QWidget;auto *outer=new QVBoxLayout(root);outer->setContentsMargins(0,0,0,0);outer->setSpacing(0);
        desktop=new WallpaperSurface;desktop->setObjectName("desktopArea");desktop->setSizePolicy(QSizePolicy::Expanding,QSizePolicy::Expanding);
        desktop->setStyleSheet("#desktopArea{background:#050a16;}");
        desktop->setContextMenuPolicy(Qt::CustomContextMenu);
        connect(desktop,&QWidget::customContextMenuRequested,this,[this](const QPoint &p){showDesktopContextMenu(desktop->mapToGlobal(p));});
        outer->addWidget(desktop,1);
        auto *bar=new QFrame;bar->setFixedHeight(48);bar->setStyleSheet("QFrame{background:rgba(3,8,18,248);border-top:1px solid #173d58;}");
        auto *barRow=new QHBoxLayout(bar);barRow->setContentsMargins(12,0,12,0);barRow->setSpacing(8);
        barRow->addStretch(1);
        launcher=new HalfDomeButton;barRow->addWidget(launcher,0,Qt::AlignHCenter|Qt::AlignTop);barRow->addStretch(1);
        clock=new QLabel;clock->setAlignment(Qt::AlignRight|Qt::AlignVCenter);clock->setStyleSheet("color:#e6f2ff;font-weight:600;padding-right:12px;");
        barRow->addWidget(clock,0,Qt::AlignRight|Qt::AlignVCenter);outer->addWidget(bar);
        setCentralWidget(root);
        connect(launcher,&QToolButton::clicked,this,&NebulaDesktop::showLauncher);
        auto *timer=new QTimer(this);connect(timer,&QTimer::timeout,this,[this]{clock->setText(QDateTime::currentDateTime().toString("HH:mm  d MMM"));});timer->start(1000);
        clock->setText(QDateTime::currentDateTime().toString("HH:mm  d MMM"));
        buildNotificationButton();loadWallpaper();
        qApp->installEventFilter(this);
        bind(QKeySequence("Meta+E"),[this]{showExplorer(HOME);});
        bind(QKeySequence("Meta+I"),[this]{showSettings();});
        bind(QKeySequence("Meta+Space"),[this]{showLauncher();});
        bind(QKeySequence("Meta+D"),[this]{showDesktop();});
        bind(QKeySequence("Meta+R"),[this]{showRunDialog();});
        bind(QKeySequence("Meta+L"),[]{QProcess::startDetached("loginctl",{"lock-session"});});
        bind(QKeySequence("Meta+X"),[this]{showQuickMenu();});
        bind(QKeySequence("Ctrl+Shift+Escape"),[this]{launchTool("xfce4-taskmanager","Gestionnaire des tâches");});
        bind(QKeySequence("Ctrl+Alt+Delete"),[this]{launchTool("xfce4-taskmanager","Gestionnaire des tâches");});
        bind(QKeySequence("Ctrl+Alt+T"),[]{QProcess::startDetached("xterm");});
        bind(QKeySequence("Ctrl++"),[this]{changeScale(0.05);});
        bind(QKeySequence("Ctrl+="),[this]{changeScale(0.05);});
        bind(QKeySequence("Ctrl+-"),[this]{changeScale(-0.05);});
        bind(QKeySequence("Ctrl+0"),[this]{setDisplayScale(1.0,false);});
        bind(QKeySequence("F1"),[this]{QMessageBox::information(this,"Raccourcis","Win+E : Explorateur\nWin+I : Paramètres\nWin+D : Bureau\nWin+R : Exécuter\nWin+L : Verrouiller\nWin+X : Menu rapide\nWin+← / → : Ancrer la fenêtre sur une moitié de l’écran\nAlt+F4 : Fermer / Alimentation\nCtrl+Shift+Échap : Gestionnaire des tâches\nCtrl+Alt+T : Terminal\nF1 : Aide");});
        setContextMenuPolicy(Qt::NoContextMenu);
    }
protected:
    void paintEvent(QPaintEvent *e) override {QMainWindow::paintEvent(e);}
private:
    QWidget *desktop{}; QLabel *clock{}; HalfDomeButton *launcher{}; QToolButton *notify{};
    QPixmap wallpaper; QDialog *dockDialog{}; QScrollArea *dockScroll{}; QWidget *dockContent{}; QList<QToolButton*> dockButtons;
    QStringList fileClipboard; bool fileClipboardCut=false;
    void bind(const QKeySequence &key,std::function<void()> fn){auto*s=new QShortcut(key,this);s->setContext(Qt::WidgetWithChildrenShortcut);connect(s,&QShortcut::activated,this,[fn]{fn();});}
    bool eventFilter(QObject *watched,QEvent *event) override {
        static QElapsedTimer uiSoundThrottle;
        if(readSetting("ui-sounds.txt","1")=="1"&&readSetting("do-not-disturb.txt","0")!="1"&&(event->type()==QEvent::MouseButtonRelease||event->type()==QEvent::Wheel)&&(!uiSoundThrottle.isValid()||uiSoundThrottle.elapsed()>140)){uiSoundThrottle.restart();QString sound="/usr/share/sounds/freedesktop/stereo/button-pressed.oga";if(QFileInfo::exists(sound))QProcess::startDetached("paplay",{sound});}
        if(event->type()!=QEvent::KeyPress)return QMainWindow::eventFilter(watched,event);
        auto *k=static_cast<QKeyEvent*>(event);auto m=k->modifiers();int key=k->key();
        if(dockDialog&&dockDialog->isVisible()){
            if(key==Qt::Key_Escape){dockDialog->close();return true;}
            if(key==Qt::Key_Left||key==Qt::Key_Right||key==Qt::Key_Up||key==Qt::Key_Down){
                if(!dockButtons.isEmpty()){
                    QWidget *focused=QApplication::focusWidget();int index=dockButtons.indexOf(qobject_cast<QToolButton*>(focused));
                    if(key==Qt::Key_Up)index=0;
                    else if(key==Qt::Key_Down)index=dockButtons.size()-1;
                    else if(key==Qt::Key_Left)index=(index<=0?dockButtons.size()-1:index-1);
                    else index=(index<0||index+1>=dockButtons.size()?0:index+1);
                    dockButtons[index]->setFocus(Qt::TabFocusReason);return true;
                }
            }
            if(key==Qt::Key_Return||key==Qt::Key_Enter||key==Qt::Key_Space){
                if(auto *button=qobject_cast<QToolButton*>(QApplication::focusWidget())){button->click();return true;}
            }
        }
        if(m.testFlag(Qt::MetaModifier)&&(key==Qt::Key_Left||key==Qt::Key_Right)){
            if(snapActiveWindow(key==Qt::Key_Right)) return true;
        }
        if(m.testFlag(Qt::AltModifier)&&key==Qt::Key_F4){handleAltF4();return true;}
        if(m.testFlag(Qt::MetaModifier)){
            if(key==Qt::Key_E){showExplorer(HOME);return true;} if(key==Qt::Key_I){showSettings();return true;}
            if(key==Qt::Key_Space){showLauncher();return true;} if(key==Qt::Key_D){showDesktop();return true;}
            if(key==Qt::Key_R){showRunDialog();return true;} if(key==Qt::Key_L){QProcess::startDetached("loginctl",{"lock-session"});return true;}
            if(key==Qt::Key_X){showQuickMenu();return true;}
        }
        if(m.testFlag(Qt::ControlModifier)&&m.testFlag(Qt::ShiftModifier)&&key==Qt::Key_Escape){launchTool("xfce4-taskmanager","Gestionnaire des tâches");return true;}
        if(m.testFlag(Qt::ControlModifier)&&m.testFlag(Qt::AltModifier)&&key==Qt::Key_T){QProcess::startDetached("xterm");return true;}
        if(m.testFlag(Qt::ControlModifier)&&(key==Qt::Key_Plus||key==Qt::Key_Equal||key==Qt::Key_Up)){changeScale(0.05);return true;}
        if(m.testFlag(Qt::ControlModifier)&&(key==Qt::Key_Minus||key==Qt::Key_Down)){changeScale(-0.05);return true;}
        if(m.testFlag(Qt::ControlModifier)&&key==Qt::Key_0){setDisplayScale(1.0,false);return true;}
        return QMainWindow::eventFilter(watched,event);
    }
    bool snapActiveWindow(bool right) {
        QWidget *target=QApplication::activeWindow();
        if(!target || target==this) return false;
        QScreen *screen=target->screen();
        if(!screen) screen=QGuiApplication::primaryScreen();
        if(!screen) return false;
        const QRect area=screen->availableGeometry();
        if(area.width()<2 || area.height()<1) return false;
        target->showNormal();
        const int leftWidth=area.width()/2;
        const QRect snapped=right
            ? QRect(area.x()+leftWidth,area.y(),area.width()-leftWidth,area.height())
            : QRect(area.x(),area.y(),leftWidth,area.height());
        target->setGeometry(snapped);
        target->raise();
        target->activateWindow();
        return true;
    }
    void closeEvent(QCloseEvent *e) override {e->ignore();showPowerDialog();}
    void handleAltF4(){
        QWidget *modal=QApplication::activeModalWidget();if(modal&&modal!=this){modal->close();return;}
        QWidget *active=QApplication::activeWindow();if(active&&active!=this){active->close();return;}showPowerDialog();
    }
    bool copyPath(const QString &src,const QString &dst){
        QFileInfo info(src);
        if(!info.exists()&&!info.isSymLink())return false;
        const QString dstAbs=QDir::cleanPath(QFileInfo(dst).absoluteFilePath());
        if(info.isSymLink()){
            QDir().mkpath(QFileInfo(dst).absolutePath());
            return QFile::link(info.symLinkTarget(),dst);
        }
        if(info.isDir()){
            const QString srcAbs=QDir::cleanPath(info.canonicalFilePath());
            if(srcAbs.isEmpty()||dstAbs==srcAbs||dstAbs.startsWith(srcAbs+QDir::separator()))return false;
            if(QFileInfo::exists(dst)||!QDir().mkpath(dst))return false;
            QDir dir(src);
            for(const QString &n:dir.entryList(QDir::AllEntries|QDir::NoDotAndDotDot|QDir::Hidden|QDir::System)){
                if(!copyPath(dir.filePath(n),QDir(dst).filePath(n)))return false;
            }
            return true;
        }
        QDir().mkpath(QFileInfo(dst).absolutePath());
        return QFile::copy(src,dst);
    }
    bool removePath(const QString &p){QFileInfo i(p);return i.isSymLink()?QFile::remove(p):(i.isDir()?QDir(p).removeRecursively():QFile::remove(p));}
    bool moveToTrash(const QString &p){
        QFileInfo source(p);
        if(!source.exists()&&!source.isSymLink())return false;
        const QString trashRoot=HOME+"/.local/share/Trash";
        const QString filesDir=trashRoot+"/files",infoDir=trashRoot+"/info";
        if(!QDir().mkpath(filesDir)||!QDir().mkpath(infoDir))return false;
        QString name=source.fileName();
        if(name.isEmpty())name="element";
        QString dst=filesDir+"/"+name;
        const QString stamp=QDateTime::currentDateTime().toString("yyyyMMddhhmmsszzz");
        if(QFileInfo::exists(dst)||QFileInfo(dst).isSymLink())dst+="_"+stamp;
        const QString infoPath=infoDir+"/"+QFileInfo(dst).fileName()+".trashinfo";
        const QString original=source.absoluteFilePath();
        if(!QDir().rename(original,dst)){
            if(!copyPath(original,dst)||!removePath(original)){removePath(dst);return false;}
        }
        QString encoded=QString::fromLatin1(QUrl::toPercentEncoding(original,"/"));
        QFile metadata(infoPath);
        if(!metadata.open(QIODevice::WriteOnly|QIODevice::Text)){
            if(!QDir().rename(dst,original)){copyPath(dst,original);removePath(dst);}
            return false;
        }
        const QByteArray data=("[Trash Info]\nPath="+encoded+"\nDeletionDate="+QDateTime::currentDateTime().toString("yyyy-MM-ddThh:mm:ss")+"\n").toUtf8();
        if(metadata.write(data)!=data.size()){
            metadata.close();QFile::remove(infoPath);
            if(!QDir().rename(dst,original)){copyPath(dst,original);removePath(dst);}
            return false;
        }
        return true;
    }
    void showDesktop(){
        if(dockDialog){dockDialog->close();dockDialog=nullptr;}
        if(QWidget *modal=QApplication::activeModalWidget())modal->close();
        desktop->setFocus(Qt::ShortcutFocusReason);
        activateWindow();
        raise();
    }

    void showPowerDialog(){
        QDialog d(this,Qt::Dialog);d.setWindowTitle("Alimentation GeniOS");d.setModal(true);d.setFixedSize(390,270);
        auto*l=new QVBoxLayout(&d);auto*t=new QLabel("Que souhaitez-vous faire ?");t->setStyleSheet("font-size:20px;font-weight:700;");l->addWidget(t);
        auto add=[&](const QString &label,const QString &command,const QStringList &args){
            auto*b=actionButton(label);l->addWidget(b);
            connect(b,&QPushButton::clicked,&d,[this,&d,label,command,args]{
                d.accept();
                if(!QProcess::startDetached(command,args))
                    QMessageBox::critical(this,"Alimentation", "Impossible d’exécuter « "+command+" ». Vérifiez les permissions et la disponibilité de systemd.");
            });
        };
        add("Mettre en veille","systemctl",{"suspend"});
        add("Redémarrer","systemctl",{"reboot"});
        add("Éteindre","systemctl",{"poweroff"});
        auto*cancel=actionButton("Annuler");l->addWidget(cancel);connect(cancel,&QPushButton::clicked,&d,&QDialog::reject);d.exec();
    }
    void showRunDialog(){
        bool ok=false;QString command=QInputDialog::getText(this,"Exécuter","Nom de commande ou application :",QLineEdit::Normal,QString(),&ok);
        if(ok&&!command.trimmed().isEmpty()&&!QProcess::startDetached("sh",{"-lc",command}))
            QMessageBox::warning(this,"Exécuter","Impossible de démarrer cette commande.");
    }
    void showQuickMenu(){
        QMenu m(this);m.addAction("Explorateur",this,[this]{showExplorer(HOME);});
        m.addAction("Paramètres",this,[this]{showSettings();});
        m.addAction("Gestionnaire des tâches",this,[this]{launchTool("xfce4-taskmanager","Gestionnaire des tâches");});
        m.addAction("Terminal",this,[]{QProcess::startDetached("xterm");});
        m.addSeparator();m.addAction("Alimentation",this,[this]{showPowerDialog();});
        m.exec(QCursor::pos());
    }
    void loadWallpaper(){
        QString path=readSetting("wallpaper.path");
        if(path.isEmpty())path=readSetting("wallpaper.txt");
        if(!path.isEmpty())wallpaper.load(path);
        if(wallpaper.isNull()){QDir d(WALLPAPERS);auto files=d.entryList({"*.png","*.jpg","*.jpeg","*.webp"},QDir::Files,QDir::Name);if(!files.isEmpty())wallpaper.load(d.filePath(files.first()));}
        updateDesktopBackground();
    }
    void updateDesktopBackground(){ static_cast<WallpaperSurface*>(desktop)->setImage(wallpaper); }

    void setDisplayScale(double value,bool automatic=false){
        gAutoUiScale=automatic;
        if(automatic){QScreen *screen=QGuiApplication::primaryScreen();gUiScale=automaticUiScale(screen?screen->geometry().size():size());}
        else gUiScale=qBound(0.50,value,1.25);
        writeSetting("display-auto.txt",gAutoUiScale?"1":"0");
        writeSetting("display-scale.txt",QString::number(gUiScale,'f',2));
        QFont base=QApplication::font();base.setPointSize(qBound(8,qRound(10*gUiScale),24));QApplication::setFont(base);
        for(QWidget *w:QApplication::topLevelWidgets()){w->setFont(base);w->updateGeometry();w->update();}
        if(dockDialog)dockDialog->updateGeometry();
        update();
    }
    void changeScale(double delta){setDisplayScale(gUiScale+delta,false);}
    void updateAutomaticScale(){
        if(!gAutoUiScale)return;
        QScreen *screen=QGuiApplication::primaryScreen();
        const double next=automaticUiScale(screen?screen->geometry().size():size());
        if(qAbs(next-gUiScale)>0.015)setDisplayScale(next,true);
    }
    void showDisplaySettings(QWidget *parent){
        QDialog d(parent?parent:this);d.setWindowTitle("Affichage — GeniOS Nebula");d.resize(480,360);
        auto *layout=new QVBoxLayout(&d);
        auto *resolution=new QLabel;resolution->setWordWrap(true);
        QScreen *screen=QGuiApplication::primaryScreen();
        auto updatePreview=[&]{QSize z=screen?screen->geometry().size():size();resolution->setText(QString("Écran détecté : %1 × %2 px\\nÉchelle appliquée : %3 %\\nMode : %4").arg(z.width()).arg(z.height()).arg(qRound(gUiScale*100)).arg(gAutoUiScale?"Automatique":"Manuel"));};
        auto *autoFit=new QCheckBox("Ajuster automatiquement à l’écran");autoFit->setChecked(gAutoUiScale);
        auto *slider=new QSlider(Qt::Horizontal);slider->setRange(50,125);slider->setSingleStep(1);slider->setValue(qRound(gUiScale*100));
        auto *percent=new QLabel(QString::number(qRound(gUiScale*100))+" %");percent->setAlignment(Qt::AlignCenter);
        auto *presets=new QHBoxLayout;
        for(int value:{50,67,75,80,90,100,110,125}){auto *b=new QPushButton(QString::number(value)+" %");presets->addWidget(b);connect(b,&QPushButton::clicked,&d,[&,value]{autoFit->setChecked(false);slider->setValue(value);setDisplayScale(value/100.0,false);percent->setText(QString::number(value)+" %");updatePreview();});}
        layout->addWidget(resolution);layout->addWidget(autoFit);layout->addWidget(percent);layout->addWidget(slider);layout->addLayout(presets);
        auto *row=new QHBoxLayout;auto *reset=new QPushButton("Réinitialiser / Auto");auto *close=new QPushButton("Fermer");row->addWidget(reset);row->addStretch();row->addWidget(close);layout->addLayout(row);
        connect(slider,&QSlider::valueChanged,&d,[&](int v){percent->setText(QString::number(v)+" %");if(!autoFit->isChecked())setDisplayScale(v/100.0,false);updatePreview();});
        connect(autoFit,&QCheckBox::toggled,&d,[&](bool on){if(on)setDisplayScale(1.0,true);else setDisplayScale(slider->value()/100.0,false);slider->setValue(qRound(gUiScale*100));updatePreview();});
        connect(reset,&QPushButton::clicked,&d,[&]{autoFit->setChecked(true);setDisplayScale(1.0,true);slider->setValue(qRound(gUiScale*100));updatePreview();});
        connect(close,&QPushButton::clicked,&d,&QDialog::accept);
        updatePreview();d.exec();
    }
    void runHardwareCommand(const QString &program,const QStringList &args,const QString &feature){
        if(!QProcess::startDetached(program,args))QMessageBox::information(this,feature,"Fonction indisponible dans cette session : "+program+". Vérifiez le pilote ou installez l’outil correspondant.");
    }
    void showNotificationCenter(){
        QDialog d(this);d.setWindowTitle("Centre de contrôle — GeniOS");d.resize(430,600);
        auto *layout=new QVBoxLayout(&d);
        auto *heading=new QLabel("Contrôles rapides");heading->setStyleSheet("font-size:22px;font-weight:700;color:#67d8ff;");layout->addWidget(heading);
        auto *date=new QLabel(QDateTime::currentDateTime().toString("dddd d MMMM yyyy  •  HH:mm"));date->setWordWrap(true);layout->addWidget(date);
        auto *wifiRow=new QHBoxLayout;auto *wifi=new QPushButton("Wi-Fi : activer / désactiver");auto *net=new QPushButton("Réseaux…");wifiRow->addWidget(wifi);wifiRow->addWidget(net);layout->addLayout(wifiRow);
        connect(wifi,&QPushButton::clicked,&d,[&]{QProcess p;p.start("nmcli",{"radio","wifi"});p.waitForFinished(1500);QString state=QString::fromLocal8Bit(p.readAllStandardOutput()).trimmed();QString target=state=="enabled"?"off":"on";runHardwareCommand("nmcli",{"radio","wifi",target},"Wi-Fi");});
        connect(net,&QPushButton::clicked,&d,[&]{launchTool("nm-connection-editor","Réseau et Wi-Fi");});
        auto *btRow=new QHBoxLayout;auto *bt=new QPushButton("Bluetooth : activer / désactiver");auto *btManager=new QPushButton("Appareils…");btRow->addWidget(bt);btRow->addWidget(btManager);layout->addLayout(btRow);
        connect(bt,&QPushButton::clicked,&d,[&]{QProcess p;p.start("rfkill",{"list","bluetooth"});p.waitForFinished(1500);QString state=QString::fromLocal8Bit(p.readAllStandardOutput());bool blocked=state.contains("Soft blocked: yes");runHardwareCommand("rfkill",{blocked?"unblock":"block","bluetooth"},"Bluetooth");});
        connect(btManager,&QPushButton::clicked,&d,[&]{launchTool("blueman-manager","Bluetooth");});
        auto *brightnessTitle=new QLabel("Luminosité");layout->addWidget(brightnessTitle);
        auto *brightness=new QSlider(Qt::Horizontal);brightness->setRange(1,100);brightness->setValue(80);brightness->setTracking(false);layout->addWidget(brightness);
        connect(brightness,&QSlider::sliderReleased,&d,[&]{QProcess p;p.start("brightnessctl",{"set",QString::number(brightness->value())+"%"});if(!p.waitForStarted(700))QMessageBox::information(&d,"Luminosité","brightnessctl n’est pas disponible. Dans VirtualBox, la luminosité peut ne pas être exposée.");});
        auto *volumeTitle=new QLabel("Volume");layout->addWidget(volumeTitle);
        auto *volume=new QSlider(Qt::Horizontal);volume->setRange(0,100);volume->setValue(readSetting("volume.txt","50").toInt());volume->setTracking(false);layout->addWidget(volume);
        connect(volume,&QSlider::sliderReleased,&d,[&]{QString v=QString::number(volume->value())+"%";if(QProcess::execute("pactl",{"set-sink-volume","@DEFAULT_SINK@",v})!=0)QMessageBox::information(&d,"Volume","Le serveur audio ou pactl n’est pas disponible.");else writeSetting("volume.txt",QString::number(volume->value()));});
        auto *modes=new QHBoxLayout;auto *airplane=new QPushButton("Mode avion");auto *dnd=new QCheckBox("Ne pas déranger");dnd->setChecked(readSetting("do-not-disturb.txt","0")=="1");modes->addWidget(airplane);modes->addWidget(dnd);layout->addLayout(modes);
        connect(airplane,&QPushButton::clicked,&d,[&]{runHardwareCommand("nmcli",{"radio","all","off"},"Mode avion");});
        connect(dnd,&QCheckBox::toggled,&d,[&](bool on){writeSetting("do-not-disturb.txt",on?"1":"0");});
        QString battery="Alimentation : état non communiqué par la machine virtuelle";
        QDir power("/sys/class/power_supply");for(const QString &entry:power.entryList(QDir::Dirs|QDir::NoDotAndDotDot)){QFile cap(power.filePath(entry+"/capacity"));if(cap.open(QIODevice::ReadOnly)){battery="Batterie : "+QString::fromLatin1(cap.readAll()).trimmed()+" %";break;}}
        auto *batteryLabel=new QLabel(battery);batteryLabel->setWordWrap(true);layout->addWidget(batteryLabel);
        auto *scale=new QPushButton("Échelle d’affichage : "+QString::number(qRound(gUiScale*100))+" %");layout->addWidget(scale);
        connect(scale,&QPushButton::clicked,&d,[&]{d.accept();showDisplaySettings(this);});
        layout->addStretch();auto *close=new QPushButton("Fermer");layout->addWidget(close);connect(close,&QPushButton::clicked,&d,&QDialog::accept);
        d.exec();
    }
    void showDesktopContextMenu(const QPoint &globalPos){
        QMenu menu(this);menu.setStyleSheet("QMenu{background:#f4f7fb;color:#000;border:1px solid #718096;padding:5px;} QMenu::item{color:#000;padding:7px 28px 7px 18px;} QMenu::item:selected{background:#cfe8ff;color:#000;} QMenu::separator{height:1px;background:#aab4c0;margin:4px 8px;}");
        QMenu *view=menu.addMenu("Affichage");view->addAction("Grandes icônes");view->addAction("Icônes moyennes");view->addAction("Petites icônes");
        QMenu *sort=menu.addMenu("Trier par");for(const QString &v:{"Nom","Taille","Type","Date de modification"})sort->addAction(v);
        menu.addAction("Actualiser",this,[this]{desktop->update();});
        QMenu *create=menu.addMenu("Nouveau");create->addAction("Dossier",this,[this]{createFolder();});create->addAction("Fichier texte",this,[this]{bool ok=false;QString n=QInputDialog::getText(this,"Nouveau fichier","Nom :",QLineEdit::Normal,"Nouveau fichier.txt",&ok);if(ok&&!n.trimmed().isEmpty()){QFile f(HOME+"/Desktop/"+n);QDir().mkpath(HOME+"/Desktop");f.open(QIODevice::WriteOnly);}});
        menu.addAction("Ouvrir dans le Terminal",this,[]{QProcess::startDetached("xterm",{"-e","sh","-lc","cd \""+HOME+"/Desktop\"; exec bash"});});
        menu.addAction("Paramètres d’affichage",this,[this]{showDisplaySettings(this);});
        menu.addAction("Personnaliser",this,[this]{chooseWallpaper();});
        const QMimeData *mime=QApplication::clipboard()->mimeData();if(mime&&(mime->hasUrls()||mime->hasText()))menu.addAction("Coller",this,[this,mime]{if(mime->hasUrls())for(const QUrl &u:mime->urls())if(u.isLocalFile()){QString dst=HOME+"/Desktop/"+QFileInfo(u.toLocalFile()).fileName();copyPath(u.toLocalFile(),dst);}});
        menu.addSeparator();menu.addAction("Propriétés",this,[this]{QStorageInfo st(HOME);QMessageBox::information(this,"Propriétés du bureau",QString("Dossier utilisateur : %1\\nEspace libre : %2").arg(HOME,humanSize(st.bytesAvailable())));});
        menu.addAction("Raccourcis clavier",this,[this]{QMessageBox::information(this,"Raccourcis","Super+E : Fichiers\\nSuper+I : Paramètres\\nSuper+Espace : Applications\\nCtrl++ / Ctrl+- : Échelle\\nCtrl+0 : Réinitialiser");});
        QPoint pos=globalPos;QSize ms=menu.sizeHint();QRect bounds=screen()->availableGeometry();pos.setX(qBound(bounds.left(),pos.x(),bounds.right()-ms.width()));pos.setY(qBound(bounds.top(),pos.y(),bounds.bottom()-ms.height()));menu.exec(pos);
    }
    void buildNotificationButton(){
        notify=new QToolButton(this);QIcon notification=QIcon(ICONS+"/notification0.png");if(notification.isNull())notification=QIcon(ICONS+"/notification.png");notify->setIcon(notification);notify->setIconSize(QSize(34,34));
        notify->setToolTip("Notifications");notify->setFixedSize(52,64);notify->setStyleSheet("QToolButton{background:rgba(4,12,26,220);border:1px solid #28739b;border-left:0;border-radius:0 16px 16px 0;padding:6px;}");
        connect(notify,&QToolButton::clicked,this,[this]{showNotificationCenter();});
        repositionNotification();
    }
    void repositionNotification(){if(!notify||!centralWidget())return;QRect r=centralWidget()->rect();notify->move(qMax(0,r.width()-notify->width()),qMax(8,(r.height()-notify->height())/2));notify->raise();}
    void resizeEvent(QResizeEvent *e) override {QMainWindow::resizeEvent(e);repositionNotification();if(gAutoUiScale)QTimer::singleShot(0,this,[this]{updateAutomaticScale();});}
    void showLauncher(){
        if(dockDialog){dockDialog->close();dockDialog->deleteLater();dockDialog=nullptr;dockButtons.clear();return;}
        dockButtons.clear();
        auto*d=new QDialog(this,Qt::Popup|Qt::FramelessWindowHint);dockDialog=d;d->setAttribute(Qt::WA_DeleteOnClose);
        d->setFixedSize(qMin(1000,width()-24),190);d->setStyleSheet("QDialog{background:transparent;}");
        auto *base=new DomeSurface(d);base->setObjectName("dockBase");base->setStyleSheet("#dockBase{background:transparent;border:0;}");
        auto *v=new QVBoxLayout(base);v->setContentsMargins(22,22,22,16);
        auto *row=new QHBoxLayout;row->setSpacing(12);
        auto *settings=makeDockButton("Paramètres","settings");settings->setFocusPolicy(Qt::StrongFocus);dockButtons.append(settings);row->addWidget(settings);connect(settings,&QToolButton::clicked,d,[this,d]{d->close();showSettings();});
        auto *scroll=new QScrollArea;scroll->setWidgetResizable(false);scroll->setVerticalScrollBarPolicy(Qt::ScrollBarAlwaysOff);scroll->setHorizontalScrollBarPolicy(Qt::ScrollBarAsNeeded);scroll->setFrameShape(QFrame::NoFrame);scroll->setFixedHeight(112);scroll->setStyleSheet("QScrollArea{background:transparent;border:0;}");
        auto *items=new QWidget;auto *icons=new QHBoxLayout(items);icons->setContentsMargins(6,4,6,4);icons->setSpacing(10);
        struct Entry{QString title,key;std::function<void()> action;};
        QList<Entry> entries={
            {"Fichiers","files",[this]{showExplorer(HOME);}},
            {"Navigateur","browser",[]{if(!QProcess::startDetached("/usr/bin/python3",{"/usr/local/bin/genios-browser.py"}))QMessageBox::warning(nullptr,"Navigateur GeniOS","Impossible de démarrer le navigateur WebKit.");}},
            {"Applications MDC","apps",[this]{showMdcManager();}},
            {"Documents","documents",[this]{showExplorer(HOME+"/Documents");}},
            {"Téléchargements","downloads",[this]{showExplorer(HOME+"/Downloads");}},
            {"Images","images",[this]{showExplorer(HOME+"/Pictures");}},
            {"Musique","music",[this]{showExplorer(HOME+"/Music");}},
            {"Vidéos","videos",[this]{showExplorer(HOME+"/Videos");}},
            {"Terminal","terminal",[]{QProcess::startDetached("xterm");}},
            {"Calculatrice","calculator",[]{if(!QProcess::startDetached("gnome-calculator"))QProcess::startDetached("xcalc");}},
            {"Caméra","camera",[]{if(!QProcess::startDetached("cheese"))QMessageBox::information(nullptr,"Caméra","Le composant caméra n’est pas disponible.");}},
            {"Éditeur de texte","documents",[]{if(!QProcess::startDetached("mousepad"))QMessageBox::information(nullptr,"Éditeur de texte","L’éditeur de texte n’est pas disponible.");}},
                    };
        QDir apps(APPS);for(const QString &f:apps.entryList({"*.MDC","*.mdc"},QDir::Files,QDir::Name)){
            const QString appName=QFileInfo(f).completeBaseName();
            entries.append({appName,"mdc",[this,f]{launchMdc(APPS+"/"+f);}});
        }
        for(const auto &entry:entries){auto*b=makeDockButton(entry.title,entry.key);b->setFocusPolicy(Qt::StrongFocus);dockButtons.append(b);icons->addWidget(b);connect(b,&QToolButton::clicked,d,[d,action=entry.action]{d->close();action();});}
        items->setFixedSize(qMax(icons->sizeHint().width(),int(entries.size()*90+12)),112);scroll->setWidget(items);dockScroll=scroll;row->addWidget(scroll,1);
        auto *power=makeDockButton("Alimentation","power");power->setFocusPolicy(Qt::StrongFocus);dockButtons.append(power);row->addWidget(power);connect(power,&QToolButton::clicked,d,[this,d,power]{QMenu m;m.addAction("Veille",this,[]{QProcess::startDetached("systemctl",{"suspend"});});m.addAction("Redémarrer",this,[]{QProcess::startDetached("systemctl",{"reboot"});});m.addAction("Éteindre",this,[]{QProcess::startDetached("systemctl",{"poweroff"});});m.exec(power->mapToGlobal(QPoint(0,-m.sizeHint().height())));d->close();});
        v->addLayout(row);auto *caption=new QLabel("GENIOS  •  NEBULA");caption->setAlignment(Qt::AlignCenter);caption->setStyleSheet("color:#6ccfff;letter-spacing:3px;font-size:10px;");v->addWidget(caption);
        auto *outer=new QVBoxLayout(d);outer->setContentsMargins(0,0,0,0);outer->addWidget(base);
        connect(d,&QDialog::finished,this,[this,d]{if(dockDialog==d)dockDialog=nullptr;});
        QPoint pos=mapToGlobal(QPoint((width()-d->width())/2,height()-barHeight()-d->height()+10));d->move(pos);d->show();d->activateWindow();if(!dockButtons.isEmpty())dockButtons.first()->setFocus(Qt::PopupFocusReason);
    }
    int barHeight()const{return 48;}
    QToolButton *makeDockButton(const QString &title,const QString &key){
        auto*b=new QToolButton;b->setToolButtonStyle(Qt::ToolButtonTextUnderIcon);b->setText(title);b->setIcon(appIcon(key));b->setIconSize(QSize(42,42));b->setFixedSize(112,104);b->setToolTip(title);b->setStyleSheet("QToolButton{background:rgba(8,19,39,220);border:1px solid #24506c;border-radius:16px;padding:4px;font-size:10px;white-space:normal;} QToolButton:hover{border:2px solid #38bdf8;background:#142c49;}");return b;
    }
    QPushButton *actionButton(const QString &text){auto*b=new QPushButton(text);b->setMinimumHeight(42);return b;}
    void launchTool(const QString &program,const QString &title){
        if(!QProcess::startDetached(program)){QMessageBox::information(this,title,"L’outil « "+program+" » n’est pas installé dans cette image.");}
    }
    void launchMdc(const QString &path){
        QString program="/usr/bin/python3";QStringList args;
        if(readSetting("game-mode.txt","0")=="1"){if(!QFileInfo::exists("/usr/bin/gamemoderun")){QMessageBox::warning(this,"Mode jeu","GameMode absent. Désactivez le mode jeu dans les paramètres.");return;}program="/usr/bin/gamemoderun";args<<"/usr/bin/python3";}
        args<<"/usr/local/bin/genios_mdc.py"<<"run"<<path;
        if(!QProcess::startDetached(program,args))QMessageBox::warning(this,"Application MDC","Impossible de lancer le moteur GeniOS MDC.");
    }
    void showMdcManager(){
        QDialog d(this);d.setWindowTitle("Applications GeniOS / MDC");d.resize(760,520);auto*l=new QVBoxLayout(&d);
        auto*title=new QLabel("Applications installées");title->setStyleSheet("font-size:22px;font-weight:600;");l->addWidget(title);
        auto*list=new QListWidget;QDir().mkpath(APPS);QDir dir(APPS);for(const QString &f:dir.entryList({"*.MDC","*.mdc"},QDir::Files,QDir::Name)){auto*i=new QListWidgetItem(appIcon("mdc"),f);i->setData(Qt::UserRole,dir.filePath(f));list->addItem(i);}l->addWidget(list);
        auto*row=new QHBoxLayout;auto*install=actionButton("Installer un fichier .MDC");auto*run=actionButton("Lancer");auto*remove=actionButton("Désinstaller");row->addWidget(install);row->addWidget(run);row->addWidget(remove);l->addLayout(row);
        connect(install,&QPushButton::clicked,&d,[&]{QString f=QFileDialog::getOpenFileName(&d,"Choisir une application GeniOS","","Applications GeniOS (*.MDC *.mdc)");if(f.isEmpty())return;QProcess p;p.start("/usr/bin/python3",{"/usr/local/bin/genios_mdc.py","install",f});p.waitForFinished(-1);QMessageBox::information(&d,"Installation",QString::fromUtf8(p.readAllStandardOutput())+QString::fromUtf8(p.readAllStandardError()));list->clear();QDir a(APPS);for(const QString &n:a.entryList({"*.MDC","*.mdc"},QDir::Files,QDir::Name)){auto*i=new QListWidgetItem(appIcon("mdc"),n);i->setData(Qt::UserRole,a.filePath(n));list->addItem(i);}});
        connect(run,&QPushButton::clicked,&d,[&]{auto*i=list->currentItem();if(i)launchMdc(i->data(Qt::UserRole).toString());});
        connect(remove,&QPushButton::clicked,&d,[&]{auto*i=list->currentItem();if(!i)return;QProcess p;p.start("/usr/bin/python3",{"/usr/local/bin/genios_mdc.py","uninstall",QFileInfo(i->text()).completeBaseName()});p.waitForFinished(-1);list->takeItem(list->row(i));});
        d.exec();
    }
    void showExplorer(const QString &startPath){
        QDialog d(this);d.setWindowTitle("Fichiers — GeniOS");d.resize(qMin(1160,width()-40),qMin(760,height()-70));
        auto*outer=new QVBoxLayout(&d);outer->setContentsMargins(12,12,12,12);outer->setSpacing(10);
        auto*header=new QHBoxLayout;auto*back=actionButton("‹");back->setFixedWidth(42);auto*forward=actionButton("›");forward->setFixedWidth(42);auto*up=actionButton("↑");up->setFixedWidth(42);auto*refresh=actionButton("↻");refresh->setFixedWidth(42);
        auto*address=new QLineEdit(startPath);auto*search=new QLineEdit;search->setPlaceholderText("Rechercher dans ce dossier…");search->setMaximumWidth(260);
        header->addWidget(back);header->addWidget(forward);header->addWidget(up);header->addWidget(refresh);header->addWidget(address,1);header->addWidget(search);outer->addLayout(header);
        auto*body=new QHBoxLayout;auto*sidebar=new QListWidget;sidebar->setFixedWidth(205);sidebar->setSpacing(4);
        const QList<QPair<QString,QString>> places={{"Accueil",HOME},{"Documents",HOME+"/Documents"},{"Images",HOME+"/Pictures"},{"Musique",HOME+"/Music"},{"Vidéos",HOME+"/Videos"},{"Téléchargements",HOME+"/Downloads"},{"Bureau",HOME+"/Desktop"},{"Applications",APPS},{"Corbeille",HOME+"/.local/share/Trash/files"}};
        for(const auto &place:places){auto*i=new QListWidgetItem(place.first);i->setData(Qt::UserRole,place.second);sidebar->addItem(i);}
        sidebar->addItem("── Stockage ──");
        for(const QStorageInfo &storage:QStorageInfo::mountedVolumes()){
            if(!storage.isValid()||!storage.isReady())continue;
            const QString label=storage.displayName().isEmpty()?storage.rootPath():storage.displayName();
            auto*i=new QListWidgetItem("▣  "+label);i->setData(Qt::UserRole,storage.rootPath());sidebar->addItem(i);
        }
        auto*model=new QFileSystemModel(&d);model->setIconProvider(new GeniOSFileIconProvider);model->setReadOnly(false);model->setFilter(QDir::AllEntries|QDir::NoDotAndDotDot|QDir::AllDirs|QDir::Files);model->setRootPath(HOME);
        auto*view=new QListView;view->setModel(model);view->setViewMode(QListView::IconMode);view->setResizeMode(QListView::Adjust);view->setMovement(QListView::Static);view->setWrapping(true);view->setWordWrap(true);view->setGridSize(QSize(112,100));view->setIconSize(QSize(46,46));view->setSelectionMode(QAbstractItemView::ExtendedSelection);
        body->addWidget(sidebar);body->addWidget(view,1);outer->addLayout(body,1);
        auto*footer=new QHBoxLayout;auto*newFolder=actionButton("Nouveau dossier");auto*newFile=actionButton("Nouveau fichier");auto*open=actionButton("Ouvrir");auto*deleteBtn=actionButton("Supprimer");auto*storageLabel=new QLabel;footer->addWidget(newFolder);footer->addWidget(newFile);footer->addWidget(open);footer->addWidget(deleteBtn);footer->addStretch();footer->addWidget(storageLabel);outer->addLayout(footer);
        QString current=QDir(startPath).absolutePath();QStringList history{current};int historyIndex=0;
        auto navigate=[&](const QString &path,bool record=true){
            QFileInfo fi(path);if(!fi.exists()||!fi.isDir())return;
            current=fi.absoluteFilePath();
            if(record){while(history.size()>historyIndex+1)history.removeLast();if(history.isEmpty()||history.last()!=current){history<<current;historyIndex=history.size()-1;}}
            address->setText(current);view->setRootIndex(model->setRootPath(current));
            QStorageInfo st(current);storageLabel->setText(st.isValid()?QString("Libre : %1 / %2").arg(humanSize(st.bytesAvailable()),humanSize(st.bytesTotal())):QString());
            back->setEnabled(historyIndex>0);forward->setEnabled(historyIndex+1<history.size());
        };
        navigate(current,false);
        connect(sidebar,&QListWidget::itemClicked,&d,[&](QListWidgetItem*i){if(i->data(Qt::UserRole).isValid())navigate(i->data(Qt::UserRole).toString());});
        connect(back,&QPushButton::clicked,&d,[&]{if(historyIndex>0){--historyIndex;navigate(history[historyIndex],false);}});
        connect(forward,&QPushButton::clicked,&d,[&]{if(historyIndex+1<history.size()){++historyIndex;navigate(history[historyIndex],false);}});
        connect(up,&QPushButton::clicked,&d,[&]{QDir x(current);if(x.cdUp())navigate(x.absolutePath());});
        connect(refresh,&QPushButton::clicked,&d,[&]{model->setRootPath(current);view->setRootIndex(model->index(current));});
        connect(address,&QLineEdit::returnPressed,&d,[&]{navigate(address->text());});
        connect(view,&QListView::doubleClicked,&d,[&](const QModelIndex&i){QString p=model->filePath(i);if(QFileInfo(p).isDir())navigate(p);else openFile(p);});
        connect(open,&QPushButton::clicked,&d,[&]{auto i=view->currentIndex();if(!i.isValid())return;QString p=model->filePath(i);if(QFileInfo(p).isDir())navigate(p);else openFile(p);});
        connect(newFolder,&QPushButton::clicked,&d,[&]{QString n=QInputDialog::getText(&d,"Nouveau dossier","Nom :");if(!n.trimmed().isEmpty())QDir(current).mkdir(n.trimmed());model->setRootPath(current);view->setRootIndex(model->index(current));});
        connect(newFile,&QPushButton::clicked,&d,[&]{QString n=QInputDialog::getText(&d,"Nouveau fichier","Nom (ex. notes.txt) :");if(n.trimmed().isEmpty())return;QFile f(current+"/"+n.trimmed());if(!f.open(QIODevice::WriteOnly))QMessageBox::warning(&d,"Fichier",f.errorString());f.close();model->setRootPath(current);view->setRootIndex(model->index(current));});
        connect(deleteBtn,&QPushButton::clicked,&d,[&]{QStringList paths;for(const QModelIndex &i:view->selectionModel()->selectedIndexes())if(i.column()==0)paths<<model->filePath(i);if(paths.isEmpty())return;if(QMessageBox::question(&d,"Supprimer","Déplacer les éléments vers la corbeille ?")==QMessageBox::Yes){for(const QString &p:paths)if(!moveToTrash(p))QMessageBox::warning(&d,"Corbeille","Impossible de déplacer : "+p);model->setRootPath(current);view->setRootIndex(model->index(current));}});
        connect(search,&QLineEdit::returnPressed,&d,[&]{QString q=search->text().trimmed();if(q.isEmpty())return;QDirIterator it(current,QStringList{"*"+q+"*"},QDir::Files|QDir::Dirs|QDir::NoDotAndDotDot,QDirIterator::Subdirectories);QStringList found;while(it.hasNext()&&found.size()<500)found<<it.next();QMessageBox::information(&d,"Résultats",found.isEmpty()?"Aucun résultat.":found.join("\n"));});
        auto refreshView=[&]{model->setRootPath(current);view->setRootIndex(model->index(current));};
         auto selected=[&]{QStringList out;for(const QModelIndex &i:view->selectionModel()->selectedIndexes())if(i.column()==0)out<<model->filePath(i);return out;};
         auto keyBind=[&](const QKeySequence &seq,std::function<void()> fn){auto *sc=new QShortcut(seq,view);sc->setContext(Qt::WidgetShortcut);connect(sc,&QShortcut::activated,view,[fn]{fn();});};
         keyBind(QKeySequence::Copy,[&]{fileClipboard=selected();fileClipboardCut=false;auto *mime=new QMimeData;QList<QUrl> urls;for(const QString &p:fileClipboard)urls<<QUrl::fromLocalFile(p);mime->setUrls(urls);QApplication::clipboard()->setMimeData(mime);});
         keyBind(QKeySequence::Cut,[&]{fileClipboard=selected();fileClipboardCut=true;auto *mime=new QMimeData;QList<QUrl> urls;for(const QString &p:fileClipboard)urls<<QUrl::fromLocalFile(p);mime->setUrls(urls);mime->setData("application/x-kde-cutselection","1");QApplication::clipboard()->setMimeData(mime);});
         keyBind(QKeySequence::Paste,[&]{
             const QMimeData *mime=QApplication::clipboard()->mimeData();
             QStringList sources;
             if(mime&&mime->hasUrls())for(const QUrl &u:mime->urls())if(u.isLocalFile())sources<<u.toLocalFile();
             const bool cut=mime&&mime->hasFormat("application/x-kde-cutselection")&&mime->data("application/x-kde-cutselection")=="1";
             for(const QString &src:sources){
                 if(QDir::cleanPath(QFileInfo(src).absoluteFilePath())==QDir::cleanPath(QFileInfo(current).absoluteFilePath()))continue;
                 QString dst=current+"/"+QFileInfo(src).fileName();
                 if(QFileInfo::exists(dst)||QFileInfo(dst).isSymLink())dst+="_copy_"+QDateTime::currentDateTime().toString("hhmmsszzz");
                 bool ok=cut?QDir().rename(src,dst):copyPath(src,dst);
                 if(!ok&&cut&&copyPath(src,dst))ok=removePath(src);
                 if(!ok)QMessageBox::warning(&d,"Coller","Échec de l’opération : "+src);
             }
             if(cut)QApplication::clipboard()->clear();
             fileClipboard.clear();fileClipboardCut=false;
             refreshView();
         });
         keyBind(QKeySequence::SelectAll,[&]{view->selectAll();});
         keyBind(QKeySequence("F2"),[&]{QStringList p=selected();if(p.size()!=1)return;bool ok=false;QString n=QInputDialog::getText(&d,"Rename","New name:",QLineEdit::Normal,QFileInfo(p.first()).fileName(),&ok);if(ok&&!n.trimmed().isEmpty()){QString dst=QFileInfo(p.first()).dir().absoluteFilePath(n);if(!QDir().rename(p.first(),dst))QMessageBox::warning(&d,"Rename","Rename failed.");refreshView();}});
         keyBind(QKeySequence("Delete"),[&]{for(const QString &p:selected())if(!moveToTrash(p))QMessageBox::warning(&d,"Corbeille","Impossible de déplacer : "+p);refreshView();});
         keyBind(QKeySequence("Shift+Delete"),[&]{if(QMessageBox::question(&d,"Delete permanently","Delete selected items permanently?")==QMessageBox::Yes)for(const QString &p:selected())removePath(p);refreshView();});
         keyBind(QKeySequence("Ctrl+Shift+N"),[&]{QString n=QInputDialog::getText(&d,"New folder","Name:");if(!n.trimmed().isEmpty())QDir(current).mkdir(n.trimmed());refreshView();});
         keyBind(QKeySequence("F5"),refreshView);
         keyBind(QKeySequence("Alt+Left"),[&]{if(historyIndex>0){--historyIndex;navigate(history[historyIndex],false);}});
         keyBind(QKeySequence("Alt+Right"),[&]{if(historyIndex+1<history.size()){++historyIndex;navigate(history[historyIndex],false);}});
         keyBind(QKeySequence("Alt+Up"),[&]{QDir x(current);if(x.cdUp())navigate(x.absolutePath());});
         keyBind(QKeySequence("Ctrl+L"),[&]{address->setFocus();address->selectAll();});
         keyBind(QKeySequence("Ctrl+W"),[&]{d.reject();});
         keyBind(QKeySequence("Ctrl+N"),[&]{showExplorer(current);});
         keyBind(QKeySequence("F3"),[&]{search->setFocus();search->selectAll();});
         keyBind(QKeySequence("F4"),[&]{address->setFocus();address->selectAll();});
         keyBind(QKeySequence("Alt+Return"),[&]{QStringList p=selected();if(p.size()==1){QFileInfo i(p.first());QMessageBox::information(&d,"Properties",QString("Name: %1\nPath: %2\nSize: %3 bytes\nModified: %4").arg(i.fileName(),i.absoluteFilePath()).arg(i.size()).arg(i.lastModified().toString()));}});
         d.exec();
    }
    void openFile(const QString &path){
        QFileInfo fi(path);const QString ext=fi.suffix().toLower();
        const QStringList textExt={"txt","md","log","csv","json","xml","html","htm","css","js","py","sh","c","cpp","h","ini","conf","cfg","yaml","yml","toml","properties"};
        const QStringList imageExt={"png","jpg","jpeg","bmp","gif","webp","svg"};
        if(textExt.contains(ext)){
            QDialog d(this);d.setWindowTitle(fi.fileName());d.resize(900,650);auto*l=new QVBoxLayout(&d);auto*editor=new QPlainTextEdit;QFile f(path);if(f.open(QIODevice::ReadOnly)){editor->setPlainText(QString::fromUtf8(f.readAll()));f.close();}editor->setReadOnly(true);l->addWidget(editor);auto*b=new QPushButton("Fermer");l->addWidget(b);connect(b,&QPushButton::clicked,&d,&QDialog::accept);d.exec();return;
        }
        if(imageExt.contains(ext)){
            QDialog d(this);d.setWindowTitle(fi.fileName());d.resize(900,650);auto*l=new QVBoxLayout(&d);auto*area=new QScrollArea;auto*label=new QLabel;label->setAlignment(Qt::AlignCenter);QPixmap image(path);if(image.isNull()){label->setText("Format d’image non pris en charge.");}else label->setPixmap(image.scaled(820,560,Qt::KeepAspectRatio,Qt::SmoothTransformation));area->setWidget(label);area->setWidgetResizable(true);l->addWidget(area);d.exec();return;
        }
        const QStringList office={"doc","docx","odt","rtf","xls","xlsx","ods","ppt","pptx","odp"};
        if(office.contains(ext)){
            QString mode=(ext=="xls"||ext=="xlsx"||ext=="ods")?"--calc":(ext=="ppt"||ext=="pptx"||ext=="odp")?"--impress":"--writer";
            if(!QProcess::startDetached("libreoffice",{mode,path})&&!QDesktopServices::openUrl(QUrl::fromLocalFile(path)))
                QMessageBox::warning(this,"Document","LibreOffice ou une application associée est indisponible.");
            return;
        }
        const QStringList archives={"zip","7z","rar","tar","gz","bz2","xz"};
        if(archives.contains(ext)){if(!QProcess::startDetached("xarchiver",{path})&&!QDesktopServices::openUrl(QUrl::fromLocalFile(path)))QMessageBox::warning(this,"Archive","Aucun gestionnaire d’archives disponible.");return;}
        const QStringList audio={"mp3","wav","ogg","oga","flac","m4a","aac","opus","wma","aiff","aif","alac","ape","amr","ac3","dts","mid","midi"};
        const QStringList video={"mp4","m4v","mkv","avi","webm","mov","ogv","ogg","mpeg","mpg","3gp","3g2","wmv","flv","f4v","vob","ts","m2ts","mts","m2v","asf","rm","rmvb","divx","mxf","mjpeg"};
        QMimeDatabase mimeDatabase;
        const QString detectedMime=mimeDatabase.mimeTypeForFile(fi,QMimeDatabase::MatchContent).name();
        const bool isAudio=detectedMime.startsWith("audio/")||audio.contains(ext);
        const bool isVideo=detectedMime.startsWith("video/")||video.contains(ext)||
                           detectedMime=="application/ogg"||detectedMime=="application/vnd.rn-realmedia";
        if(isAudio||isVideo){
            if(!fi.exists()||!fi.isFile()||!fi.isReadable()){
                QMessageBox::warning(this,"Lecteur multimédia","Le fichier est introuvable ou illisible : "+fi.absoluteFilePath());return;
            }
            QDir().mkpath(ROOT+"/Cache");
            const QString logPath=ROOT+"/Cache/mpv-last.log";
            QStringList args={"--no-config","--force-window=yes","--keep-open=no","--hwdec=no",
                              "--vo=auto","--ao=auto","--msg-level=all=warn",
                              "--log-file="+logPath,"--",fi.absoluteFilePath()};
            const QString mpv=QStandardPaths::findExecutable("mpv");
            if(!mpv.isEmpty()&&QProcess::startDetached(mpv,args,fi.absolutePath())){
                qInfo().noquote()<<"[MEDIA] MPV lancé :"<<fi.absoluteFilePath()<<"MIME:"<<detectedMime;
                return;
            }
            const QString vlc=QStandardPaths::findExecutable("vlc");
            if(!vlc.isEmpty()&&QProcess::startDetached(vlc,{"--started-from-file",fi.absoluteFilePath()},fi.absolutePath())){
                qInfo().noquote()<<"[MEDIA] VLC lancé en secours :"<<fi.absoluteFilePath();
                return;
            }
            if(QDesktopServices::openUrl(QUrl::fromLocalFile(fi.absoluteFilePath())))return;
            QMessageBox::warning(this,"Lecteur multimédia",
                "Aucun lecteur n’a pu ouvrir ce fichier. Vérifiez le journal : "+logPath);
            return;
        }
        if(ext=="pdf"){showPdf(path);return;}
        if(!QDesktopServices::openUrl(QUrl::fromLocalFile(path)))
            QMessageBox::warning(this,"Ouverture","Aucune application associée à ce type de fichier.");
    }
    void showPdf(const QString &path){
        QDialog d(this);d.setWindowTitle(QFileInfo(path).fileName());d.resize(qMin(1100,width()-30),qMin(780,height()-50));
        auto *layout=new QVBoxLayout(&d);auto *imageLabel=new QLabel;imageLabel->setAlignment(Qt::AlignCenter);
        auto *scroll=new QScrollArea;scroll->setWidget(imageLabel);scroll->setWidgetResizable(true);layout->addWidget(scroll,1);
        auto *row=new QHBoxLayout;auto *prev=actionButton("Page précédente");auto *next=actionButton("Page suivante");auto *status=new QLabel;row->addWidget(prev);row->addWidget(next);row->addStretch();row->addWidget(status);layout->addLayout(row);
        QProcess info;info.start("pdfinfo",{path});info.waitForFinished(4000);QString infoText=QString::fromLocal8Bit(info.readAllStandardOutput());
        QRegularExpression re("Pages:\\s+(\\d+)");auto match=re.match(infoText);int pages=match.hasMatch()?match.captured(1).toInt():1;int page=1;
        const QString prefix=QString("/tmp/genios-pdf-%1").arg(QCoreApplication::applicationPid());
        auto render=[&]{QProcess p;p.start("pdftoppm",{"-f",QString::number(page),"-l",QString::number(page),"-singlefile","-scale-to","1800","-png",path,prefix});p.waitForFinished(15000);QPixmap pm(prefix+".png");if(pm.isNull()){imageLabel->setText("Impossible de lire cette page PDF.");}else imageLabel->setPixmap(pm);status->setText(QString("Page %1 / %2").arg(page).arg(pages));prev->setEnabled(page>1);next->setEnabled(page<pages);};
        connect(prev,&QPushButton::clicked,&d,[&]{if(page>1){--page;render();}});
        connect(next,&QPushButton::clicked,&d,[&]{if(page<pages){++page;render();}});
        render();d.exec();QFile::remove(prefix+".png");
    }
    void createFolder(){QDir().mkpath(HOME+"/New Folder");showExplorer(HOME);}
    void chooseWallpaper(){
        QString path=QFileDialog::getOpenFileName(this,"Choisir le fond d’écran",HOME+"/Pictures","Images (*.png *.jpg *.jpeg *.webp *.bmp)");
        if(path.isEmpty())return;QPixmap image(path);if(image.isNull()){QMessageBox::warning(this,"Fond d’écran","Image illisible.");return;}
        wallpaper=image;writeSetting("wallpaper.path",path);updateDesktopBackground();
    }
    void showSettings(){
        QDialog d(this);d.setWindowTitle("Paramètres GeniOS");d.resize(qMin(1040,width()-40),qMin(720,height()-60));
        auto*outer=new QVBoxLayout(&d);auto*heading=new QLabel("Paramètres");heading->setStyleSheet("font-size:26px;font-weight:700;");outer->addWidget(heading);
        auto*search=new QLineEdit;search->setPlaceholderText("Rechercher un paramètre…");outer->addWidget(search);
        auto*body=new QHBoxLayout;auto*categories=new QListWidget;categories->setFixedWidth(230);auto*right=new QWidget;auto*grid=new QGridLayout(right);grid->setAlignment(Qt::AlignTop);auto*scroll=new QScrollArea;scroll->setWidgetResizable(true);scroll->setWidget(right);body->addWidget(categories);body->addWidget(scroll,1);outer->addLayout(body,1);
        struct Cat{QString name,desc;QStringList actions;};
        const QList<Cat> cats={
            {"Système","Informations système, stockage et maintenance.",{"À propos","Stockage","Gestionnaire des tâches"}},
            {"Affichage","Résolution, mise à l’échelle, luminosité et adaptation de l’interface.",{"Échelle d’affichage","Écran","Luminosité"}},
            {"Bluetooth et appareils","Périphériques, clavier, souris, USB.",{"Bluetooth","Imprimantes","Souris et pavé tactile","Clavier","Manette et contrôleurs"}},
            {"Réseau et Internet","Wi-Fi, Ethernet, VPN et partage.",{"Wi-Fi et Ethernet","VPN","État du réseau"}},
            {"Personnalisation","Fond d’écran, thème, icônes et barre des tâches.",{"Arrière-plan","Thème","Taille du texte","Langue de l’interface"}},
            {"Applications","Applications installées et démarrage.",{"Applications installées","Applications MDC","Applications au démarrage"}},
            {"Heure et langue","Date, heure et langue.",{"Date et heure","Langue et région"}},
            {"Jeux","Manettes et performances graphiques.",{"Manette et contrôleurs","Mode jeu","Performances graphiques"}},
            {"Accessibilité","Taille du texte et contraste.",{"Taille du texte","Contraste"}},
            {"Notifications et sons","Contrôles de notifications et sons de l’interface.",{"Ne pas déranger","Sons de l’interface"}},
            {"Confidentialité et sécurité","Sécurité et pare-feu.",{"Pare-feu","Journaux système"}},
            {"Mise à jour et maintenance","Maintenance locale et diagnostics.",{"Mises à jour","Sauvegarde","Diagnostics"}},
            {"Son","Volume et périphériques audio.",{"Volume","Sortie audio","Entrée audio"}}
        };
        for(const auto &c:cats)categories->addItem(c.name);
        auto clear=[&]{while(QLayoutItem*i=grid->takeAt(0)){if(i->widget())i->widget()->deleteLater();delete i;}};
        auto showPage=[&](int index){
            if(index<0||index>=cats.size())return;clear();const Cat c=cats[index];
            auto*desc=new QLabel(c.desc);desc->setWordWrap(true);desc->setStyleSheet("color:#9bb5cc;padding:8px;");grid->addWidget(desc,0,0,1,2);
            int n=0;for(const QString &action:c.actions){auto*b=actionButton(action);grid->addWidget(b,1+n/2,n%2);++n;connect(b,&QPushButton::clicked,&d,[&,action]{applySettingAction(action,&d);});}
        };
        connect(categories,&QListWidget::currentRowChanged,&d,showPage);
        connect(search,&QLineEdit::textChanged,&d,[&](const QString&q){for(int i=0;i<categories->count();++i)categories->item(i)->setHidden(!q.isEmpty()&&!categories->item(i)->text().contains(q,Qt::CaseInsensitive));});
        categories->setCurrentRow(0);d.exec();
    }
    QString settingCommandOutput(const QString &program,const QStringList &args={},int timeout=4000){
        QProcess p;p.start(program,args);if(!p.waitForStarted(1000)||!p.waitForFinished(timeout))return {};
        if(p.exitStatus()!=QProcess::NormalExit||p.exitCode()!=0)return {};
        return QString::fromLocal8Bit(p.readAllStandardOutput()).trimmed();
    }
    void showStartupSettings(QWidget *parent){
        QString path=ROOT+"/Settings/startup.cfg";QDialog d(parent);d.setWindowTitle("Applications au démarrage");d.resize(600,420);
        auto *l=new QVBoxLayout(&d);l->addWidget(new QLabel("Une application MDC par ligne. Les lignes commençant par # sont ignorées."));
        auto *edit=new QPlainTextEdit;QFile in(path);if(in.open(QIODevice::ReadOnly|QIODevice::Text)){edit->setPlainText(QString::fromUtf8(in.readAll()));in.close();}l->addWidget(edit,1);
        auto *row=new QHBoxLayout;auto *save=new QPushButton("Enregistrer");auto *close=new QPushButton("Fermer");row->addStretch();row->addWidget(save);row->addWidget(close);l->addLayout(row);
        connect(save,&QPushButton::clicked,&d,[&,path]{QDir().mkpath(QFileInfo(path).absolutePath());QFile out(path);if(!out.open(QIODevice::WriteOnly|QIODevice::Text|QIODevice::Truncate)){QMessageBox::warning(&d,"Démarrage","Impossible d’enregistrer.");return;}out.write(edit->toPlainText().toUtf8());out.close();QMessageBox::information(&d,"Démarrage","Liste enregistrée.");});
        connect(close,&QPushButton::clicked,&d,&QDialog::accept);d.exec();
    }
    void showDateTimeSettings(QWidget *parent){
        QDialog d(parent);d.setWindowTitle("Date et heure");d.resize(520,220);auto *l=new QVBoxLayout(&d);
        auto *now=new QLabel("Heure système : "+QDateTime::currentDateTime().toString("dddd d MMMM yyyy — HH:mm:ss"));l->addWidget(now);
        auto *zone=new QComboBox;zone->setEditable(true);QString zones=settingCommandOutput("timedatectl",{"list-timezones"},8000);zone->addItems(zones.split('\n',Qt::SkipEmptyParts));
        QString current=settingCommandOutput("timedatectl",{"show","-p","Timezone","--value"});int idx=zone->findText(current);if(idx>=0)zone->setCurrentIndex(idx);else zone->setCurrentText(current);
        auto *ntp=new QCheckBox("Régler automatiquement l’heure (NTP)");ntp->setChecked(settingCommandOutput("timedatectl",{"show","-p","NTP","--value"})=="yes");
        l->addWidget(new QLabel("Fuseau horaire"));l->addWidget(zone);l->addWidget(ntp);
        auto *row=new QHBoxLayout;auto *apply=new QPushButton("Appliquer");auto *close=new QPushButton("Fermer");row->addStretch();row->addWidget(apply);row->addWidget(close);l->addLayout(row);
        connect(apply,&QPushButton::clicked,&d,[&]{QString tz=zone->currentText().trimmed();if(!tz.isEmpty()&&QProcess::execute("pkexec",{"timedatectl","set-timezone",tz})!=0){QMessageBox::warning(&d,"Date et heure","Autorisation administrateur ou service systemd indisponible.");return;}if(QProcess::execute("pkexec",{"timedatectl","set-ntp",ntp->isChecked()?"true":"false"})!=0){QMessageBox::warning(&d,"Date et heure","Impossible de modifier NTP.");return;}now->setText("Heure système : "+QDateTime::currentDateTime().toString("dddd d MMMM yyyy — HH:mm:ss"));QMessageBox::information(&d,"Date et heure","Réglages appliqués.");});
        connect(close,&QPushButton::clicked,&d,&QDialog::accept);d.exec();
    }
    void showResolutionSettings(QWidget *parent){
        QDialog d(parent);d.setWindowTitle("Résolution de l’écran");d.resize(480,220);auto *l=new QVBoxLayout(&d);
        QProcess p;p.start("xrandr",{"--query"});p.waitForFinished(3000);QString output=QString::fromLocal8Bit(p.readAllStandardOutput());
        QRegularExpression outRe("^([^\\s]+) connected",QRegularExpression::MultilineOption);auto out=outRe.match(output);QString outputName=out.hasMatch()?out.captured(1):QString();
        QRegularExpression modeRe("^\\s+(\\d+x\\d+)(?:\\s+[0-9.]+)?",QRegularExpression::MultilineOption);QStringList modes;auto it=modeRe.globalMatch(output);while(it.hasNext()){QString v=it.next().captured(1);if(!modes.contains(v))modes<<v;}
        QSize size=QGuiApplication::primaryScreen()?QGuiApplication::primaryScreen()->geometry().size():QSize();l->addWidget(new QLabel(QString("Résolution actuelle : %1 × %2").arg(size.width()).arg(size.height())));
        auto *combo=new QComboBox;modes.sort();combo->addItems(modes);l->addWidget(combo);auto *note=new QLabel(outputName.isEmpty()?"Le pilote ne fournit aucune résolution modifiable.":"Choisissez une résolution annoncée par le pilote.");note->setWordWrap(true);l->addWidget(note);
        auto *row=new QHBoxLayout;auto *apply=new QPushButton("Appliquer");auto *close=new QPushButton("Fermer");row->addStretch();row->addWidget(apply);row->addWidget(close);l->addLayout(row);apply->setEnabled(!outputName.isEmpty()&&!modes.isEmpty());
        connect(apply,&QPushButton::clicked,&d,[&]{QString mode=combo->currentText();if(QProcess::execute("xrandr",{"--output",outputName,"--mode",mode})!=0){QMessageBox::warning(&d,"Affichage","Le pilote a refusé cette résolution.");return;}writeSetting("display-resolution.txt",mode);updateAutomaticScale();QMessageBox::information(&d,"Affichage","Résolution appliquée.");});
        connect(close,&QPushButton::clicked,&d,&QDialog::accept);d.exec();
    }
    void showDiagnostics(QWidget *parent){
        QStringList lines;auto add=[&](const QString &title,const QString &cmd,const QStringList &args){QString v=settingCommandOutput(cmd,args,5000);lines<<("=== "+title+" ===")<<(v.isEmpty()?"Information indisponible":v)<<"";};
        add("Système","uname",{"-a"});add("Stockage","lsblk",{"-o","NAME,SIZE,TYPE,FSTYPE,MOUNTPOINT"});add("Réseau","nmcli",{"device","status"});add("USB","lsusb",{});add("Audio","pactl",{"info"});add("Espace disque","df",{"-h"});
        QDialog d(parent);d.setWindowTitle("Diagnostics GeniOS");d.resize(740,560);auto *l=new QVBoxLayout(&d);auto *view=new QPlainTextEdit;view->setReadOnly(true);view->setPlainText(lines.join('\n'));l->addWidget(view,1);auto *close=new QPushButton("Fermer");l->addWidget(close);connect(close,&QPushButton::clicked,&d,&QDialog::accept);d.exec();
    }
    void applyTheme(const QString &choice){
        QPalette p;
        if(choice=="Contraste élevé"){p.setColor(QPalette::Window,QColor(0,0,0));p.setColor(QPalette::WindowText,Qt::white);p.setColor(QPalette::Base,QColor(0,0,0));p.setColor(QPalette::Text,Qt::white);p.setColor(QPalette::Button,QColor(20,20,20));p.setColor(QPalette::ButtonText,Qt::yellow);p.setColor(QPalette::Highlight,QColor(0,100,200));p.setColor(QPalette::HighlightedText,Qt::white);}
        else if(choice=="Clair"){p.setColor(QPalette::Window,QColor(238,243,249));p.setColor(QPalette::WindowText,QColor(20,30,45));p.setColor(QPalette::Base,Qt::white);p.setColor(QPalette::Text,QColor(20,30,45));p.setColor(QPalette::Button,QColor(225,233,243));p.setColor(QPalette::ButtonText,QColor(20,30,45));p.setColor(QPalette::Highlight,QColor(35,130,210));p.setColor(QPalette::HighlightedText,Qt::white);}
        else{p.setColor(QPalette::Window,QColor(7,14,29));p.setColor(QPalette::WindowText,QColor(225,239,255));p.setColor(QPalette::Base,QColor(10,20,38));p.setColor(QPalette::Text,QColor(225,239,255));p.setColor(QPalette::Button,QColor(16,34,58));p.setColor(QPalette::ButtonText,QColor(225,239,255));p.setColor(QPalette::Highlight,QColor(38,155,220));p.setColor(QPalette::HighlightedText,Qt::white);}
        QApplication::setPalette(p);writeSetting("theme.txt",choice);
    }
    void applySettingAction(const QString &name,QWidget *parent){
        if(name=="Arrière-plan"){chooseWallpaper();return;}
        if(name=="Échelle d’affichage"){showDisplaySettings(parent);return;}
        if(name=="Applications MDC"||name=="Applications installées"){showMdcManager();return;}
        if(name=="Applications au démarrage"){showStartupSettings(parent);return;}
        if(name=="À propos"){QMessageBox::information(parent,"À propos","GeniOS Nebula — Qt 6\n"+QSysInfo::prettyProductName()+"\nNoyau : "+QSysInfo::kernelVersion()+"\nArchitecture : "+QSysInfo::currentCpuArchitecture());return;}
        if(name=="Stockage"){QString info;for(const auto&s:QStorageInfo::mountedVolumes())if(s.isValid()&&s.isReady())info+=s.rootPath()+"\n"+humanSize(s.bytesAvailable())+" libres / "+humanSize(s.bytesTotal())+"\n\n";QMessageBox::information(parent,"Stockage",info.isEmpty()?"Aucun volume disponible.":info);return;}
        if(name=="Écran"){showResolutionSettings(parent);return;}
        if(name=="Échelle d’affichage"){showDisplaySettings(parent);return;}
        if(name=="Thème"){QStringList options={"Nebula sombre","Clair","Contraste élevé"};QString current=readSetting("theme.txt","Nebula sombre");bool ok=false;QString choice=QInputDialog::getItem(parent,"Thème","Choisir :",options,qMax(0,options.indexOf(current)),false,&ok);if(ok)applyTheme(choice);return;}
        if(name=="Contraste"){applyTheme(readSetting("theme.txt","Nebula sombre")=="Contraste élevé"?"Nebula sombre":"Contraste élevé");return;}
        if(name=="Taille du texte"){bool ok=false;int size=QInputDialog::getInt(parent,"Taille du texte","Taille (8–24) :",readSetting("font-size.txt","10").toInt(),8,24,1,&ok);if(ok){writeSetting("font-size.txt",QString::number(size));QFont f=QApplication::font();f.setPointSize(qBound(8,qRound(size*gUiScale),24));QApplication::setFont(f);for(QWidget *w:QApplication::topLevelWidgets())w->setFont(f);}return;}
        if(name=="Langue de l’interface"||name=="Langue et région"){QStringList labels={"Français","English","Español"};QStringList values={"fr_FR.UTF-8","en_US.UTF-8","es_ES.UTF-8"};bool ok=false;int cur=values.indexOf(readSetting("language.txt","fr_FR.UTF-8"));if(cur<0)cur=0;QString choice=QInputDialog::getItem(parent,"Langue","Langue préférée pour les applications :",labels,cur,false,&ok);if(ok){QString locale=values[labels.indexOf(choice)];writeSetting("language.txt",locale);qputenv("LANG",locale.toUtf8());QMessageBox::information(parent,"Langue","Préférence enregistrée pour les applications lancées ensuite. L’interface GeniOS reste en français dans cette version.");}return;}
        if(name=="Ne pas déranger"){bool on=readSetting("do-not-disturb.txt","0")=="1";auto choice=QMessageBox::question(parent,name,QString("Ne pas déranger est %1. Voulez-vous %2 ?").arg(on?"activé":"désactivé",on?"le désactiver":"l’activer"),QMessageBox::Yes|QMessageBox::No);writeSetting("do-not-disturb.txt",choice==QMessageBox::Yes?(on?"0":"1"):(on?"1":"0"));return;}
        if(name=="Sons de l’interface"){bool on=readSetting("ui-sounds.txt","1")=="1";writeSetting("ui-sounds.txt",on?"0":"1");QMessageBox::information(parent,name,on?"Sons de l’interface désactivés.":"Sons de l’interface activés.");return;}
        if(name=="Luminosité"){QProcess p;p.start("brightnessctl",{"get"});p.waitForFinished(1500);int cur=QString::fromLocal8Bit(p.readAllStandardOutput()).toInt();p.start("brightnessctl",{"max"});p.waitForFinished(1500);int mx=QString::fromLocal8Bit(p.readAllStandardOutput()).toInt();int initial=mx>0?qBound(1,cur*100/mx,100):80;bool ok=false;int value=QInputDialog::getInt(parent,"Luminosité","Luminosité (%) :",initial,1,100,1,&ok);if(ok&&QProcess::execute("brightnessctl",{"set",QString::number(value)+"%"})!=0)QMessageBox::warning(parent,"Luminosité","Le pilote ne permet pas ce réglage sur cet appareil.");return;}
        if(name=="Volume"){bool ok=false;int vol=QInputDialog::getInt(parent,"Volume","Volume (%) :",50,0,100,5,&ok);if(ok){QProcess::execute("pactl",{"set-sink-volume","@DEFAULT_SINK@",QString::number(vol)+"%"});writeSetting("volume.txt",QString::number(vol));}return;}
        if(name=="Mode jeu"||name=="Performances graphiques"){bool enabled=readSetting("game-mode.txt","0")=="1";auto choice=QMessageBox::question(parent,name,QString("Mode jeu actuellement %1. Activer GameMode pour les applications MDC ?").arg(enabled?"activé":"désactivé"),QMessageBox::Yes|QMessageBox::No|QMessageBox::Cancel);if(choice!=QMessageBox::Cancel){bool next=choice==QMessageBox::Yes;if(next&&!QFileInfo::exists("/usr/bin/gamemoderun")){QMessageBox::warning(parent,name,"GameMode n’est pas installé.");return;}writeSetting("game-mode.txt",next?"1":"0");}return;}
        QString program;
        if(name=="Wi-Fi et Ethernet"||name=="VPN"||name=="État du réseau")program="nm-connection-editor";
        else if(name=="Bluetooth")program="blueman-manager";
        else if(name=="Imprimantes")program="system-config-printer";
        else if(name=="Souris et pavé tactile")program="xfce4-mouse-settings";
        else if(name=="Clavier")program="xfce4-keyboard-settings";
        else if(name=="Manette et contrôleurs")program="jstest-gtk";
        else if(name=="Sortie audio"||name=="Entrée audio")program="pavucontrol";
        else if(name=="Pare-feu")program="firewall-config";
        else if(name=="Gestionnaire des tâches")program="xfce4-taskmanager";
        else if(name=="Date et heure"){showDateTimeSettings(parent);return;}
        else if(name=="Diagnostics"){showDiagnostics(parent);return;}
        else if(name=="Mises à jour"){if(!QProcess::startDetached("xterm",{"-e","sh","-lc","pkexec apt-get update && pkexec apt-get upgrade"}))QMessageBox::warning(parent,name,"Terminal ou gestionnaire de paquets indisponible.");return;}
        else if(name=="Sauvegarde"){QString target=QFileDialog::getSaveFileName(parent,"Créer une sauvegarde",QDir::homePath()+"/GeniOS-backup.tar.gz","Archive gzip (*.tar.gz)");if(!target.isEmpty()&&!QProcess::startDetached("tar",{"-czf",target,"-C",HOME,"--ignore-failed-read","Documents","Desktop","Pictures","Music","Videos"}))QMessageBox::warning(parent,name,"Impossible de démarrer la sauvegarde.");return;}
        else if(name=="Journaux système")program="xterm";
        if(!program.isEmpty()){if(!QProcess::startDetached(program))QMessageBox::information(parent,name,"L’outil système « "+program+" » n’est pas installé.");return;}
        QMessageBox::information(parent,name,"Aucun outil système correspondant n’est installé dans cette image.");
    }
};
int main(int argc,char**argv){
    qputenv("LANG",readSetting("language.txt","fr_FR.UTF-8").toUtf8());
    QApplication app(argc,argv);QApplication::setApplicationName("GeniOS Nebula");
    gAutoUiScale=readSetting("display-auto.txt","1")!="0";
    gUiScale=qBound(0.50,readSetting("display-scale.txt","1.0").toDouble(),1.25);
    QFont font=app.font();font.setPointSize(qBound(8,qRound(readSetting("font-size.txt","10").toInt()*gUiScale),24));app.setFont(font);QString savedTheme=readSetting("theme.txt","Nebula sombre");if(savedTheme=="Clair"||savedTheme=="Contraste élevé"){QPalette pal;if(savedTheme=="Contraste élevé"){pal.setColor(QPalette::Window,QColor(0,0,0));pal.setColor(QPalette::WindowText,Qt::white);pal.setColor(QPalette::Base,QColor(0,0,0));pal.setColor(QPalette::Text,Qt::white);pal.setColor(QPalette::Button,QColor(20,20,20));pal.setColor(QPalette::ButtonText,Qt::yellow);pal.setColor(QPalette::Highlight,QColor(0,100,200));pal.setColor(QPalette::HighlightedText,Qt::white);}else{pal.setColor(QPalette::Window,QColor(238,243,249));pal.setColor(QPalette::WindowText,QColor(20,30,45));pal.setColor(QPalette::Base,Qt::white);pal.setColor(QPalette::Text,QColor(20,30,45));pal.setColor(QPalette::Button,QColor(225,233,243));pal.setColor(QPalette::ButtonText,QColor(20,30,45));pal.setColor(QPalette::Highlight,QColor(35,130,210));pal.setColor(QPalette::HighlightedText,Qt::white);}app.setPalette(pal);}
    NebulaDesktop desktop;desktop.showFullScreen();
    QTimer::singleShot(0,&desktop,[&desktop]{if(gAutoUiScale)gUiScale=automaticUiScale(desktop.screen()->geometry().size());QFont f=QApplication::font();f.setPointSize(qBound(8,qRound(readSetting("font-size.txt","10").toInt()*gUiScale),24));QApplication::setFont(f);});
    qInfo().noquote()<<"[GENIOS_DESKTOP_CPP] Qt interface visible";
    return app.exec();
}
#include "main.moc"
