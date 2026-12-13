#include <QApplication>
#include <QMainWindow>
#include <QWidget>
#include <QPainter>
#include <QPaintEvent>
#include <QHBoxLayout>
#include <QVBoxLayout>
#include <QGridLayout>
#include <QPushButton>
#include <QLabel>
#include <QMenu>
#include <QFileDialog>
#include <QFileSystemModel>
#include <QTreeView>
#include <QDialog>
#include <QScrollArea>
#include <QShortcut>
#include <QKeySequence>
#include <QProcess>
#include <QDir>
#include <QStandardPaths>
#include <QDateTime>
#include <QTimer>
#include <QMessageBox>
#include <QDesktopServices>
#include <QUrl>
#include <QScreen>
#include <QGuiApplication>
#include <QPixmap>
#include <QFileInfo>
#include <QFile>
#include <QIcon>
#include <QDebug>
#include <QFrame>
#include <QSizePolicy>

static const QString ICONS="/usr/share/genios/icons";
static const QString WALLPAPERS="/usr/share/genios/wallpapers";
static const QString HOME=QDir::homePath();

class NebulaDesktop final : public QWidget {
    Q_OBJECT
public:
    explicit NebulaDesktop(QWidget *parent=nullptr):QWidget(parent) {
        setObjectName("desktop"); setFocusPolicy(Qt::StrongFocus);
        setStyleSheet("#desktop{background:#050a16;color:#e6f2ff;} QPushButton{color:#e6f2ff;background:#101d35;border:1px solid #24506c;border-radius:10px;padding:8px;} QPushButton:hover{border:1px solid #38bdf8;background:#172b49;} QDialog{background:#080f20;color:#e6f2ff;} QTreeView{background:#0b1628;color:#e6f2ff;}");
        auto *root=new QVBoxLayout(this); root->setContentsMargins(0,0,0,0); root->addStretch();
        auto *bar=new QFrame; bar->setStyleSheet("QFrame{background:rgba(5,10,20,248);border-top:1px solid #163b55;}");
        auto *row=new QHBoxLayout(bar); row->setContentsMargins(12,5,12,5);
        auto *settings=makeButton("⚙","Paramètres"); row->addWidget(settings);
        auto *explorer=makeButton("▣","Explorateur"); row->addWidget(explorer);
        auto *launcher=makeButton("","GeniOS Nebula"); launcher->setIcon(QIcon(ICONS+"/demi_cercle.png")); launcher->setIconSize(QSize(46,34)); launcher->setMinimumWidth(86); row->addWidget(launcher);
        row->addStretch();
        auto *notify=makeButton("☷","Notifications"); notify->setIcon(QIcon(ICONS+"/notification.png")); notify->setIconSize(QSize(25,25)); row->addWidget(notify);
        clock=new QLabel; row->addWidget(clock); root->addWidget(bar);
        connect(settings,&QPushButton::clicked,this,&NebulaDesktop::showSettings);
        connect(explorer,&QPushButton::clicked,this,&NebulaDesktop::showExplorer);
        connect(launcher,&QPushButton::clicked,this,&NebulaDesktop::showLauncher);
        connect(notify,&QPushButton::clicked,this,[this]{QMessageBox::information(this,"Notifications","Aucune nouvelle notification.");});
        auto *timer=new QTimer(this); connect(timer,&QTimer::timeout,this,[this]{clock->setText(QDateTime::currentDateTime().toString("HH:mm  d MMM"));}); timer->start(1000);
        clock->setText(QDateTime::currentDateTime().toString("HH:mm  d MMM"));
        bind(Qt::Key_F1,[this]{QMessageBox::information(this,"Raccourcis","Super+E : Explorateur\nSuper+I : Paramètres\nSuper+Espace : Lanceur\nSuper+D : Afficher le bureau\nCtrl+Alt+T : Terminal\nF1 : Aide");});
        bind(Qt::META|Qt::Key_E,[this]{showExplorer();});
        bind(Qt::META|Qt::Key_I,[this]{showSettings();});
        bind(Qt::META|Qt::Key_Space,[this]{showLauncher();});
        bind(Qt::META|Qt::Key_D,[this]{showMinimized();});
        bind(Qt::CTRL|Qt::ALT|Qt::Key_T,[this]{QProcess::startDetached("xterm");});
        setContextMenuPolicy(Qt::CustomContextMenu);
        connect(this,&QWidget::customContextMenuRequested,this,[this](const QPoint&p){QMenu m(this);m.addAction("Nouveau dossier",this,[this]{QDir(HOME+"/Desktop").mkpath("Nouveau dossier");});m.addAction("Changer le fond d’écran",this,&NebulaDesktop::chooseWallpaper);m.addAction("Paramètres",this,&NebulaDesktop::showSettings);m.addAction("À propos de GeniOS",this,[this]{QMessageBox::about(this,"GeniOS Nebula","Bureau natif C++ / Qt 6\nApplications MDC conservées.");});m.exec(mapToGlobal(p));});
        loadWallpaper();
    }
protected:
    void paintEvent(QPaintEvent*) override {
        QPainter p(this); p.fillRect(rect(),QColor("#050a16"));
        if(!wallpaper.isNull()) p.drawPixmap(rect(),wallpaper);
        p.setPen(QColor(255,255,255,190)); p.setFont(QFont("Sans Serif",10,QFont::DemiBold));
        p.drawText(QRect(18,18,300,24),Qt::AlignLeft,"GeniOS Nebula");
    }
private:
    QLabel *clock{}; QPixmap wallpaper;
    QPushButton *makeButton(const QString&t,const QString&tip){auto*b=new QPushButton(t,this);b->setToolTip(tip);b->setMinimumHeight(40);return b;}
    template<class F> void bind(QKeySequence::StandardKey) {}
    template<class F> void bind(const QKeySequence &key,F fn){auto*s=new QShortcut(key,this);connect(s,&QShortcut::activated,this,fn);}
    void loadWallpaper(){
        QFile config("/opt/genios/Settings/wallpaper.path");
        if(config.open(QIODevice::ReadOnly|QIODevice::Text)){
            const QString path=QString::fromUtf8(config.readAll()).trimmed();
            QPixmap saved(path); if(!saved.isNull()){wallpaper=saved;return;}
        }
        QDir d(WALLPAPERS);auto files=d.entryInfoList({"*.png","*.jpg","*.jpeg","*.webp"},QDir::Files);
        if(!files.isEmpty())wallpaper=QPixmap(files.first().absoluteFilePath());
    }
    void showLauncher(){QMenu m(this);m.addAction("Explorateur",this,&NebulaDesktop::showExplorer);m.addAction("Paramètres",this,&NebulaDesktop::showSettings);m.addAction("Changer le fond",this,&NebulaDesktop::chooseWallpaper);m.addAction("Terminal",this,[]{QProcess::startDetached("xterm");});m.addSeparator();m.addAction("Éteindre",this,[]{QProcess::startDetached("systemctl",{"poweroff"});});m.addAction("Redémarrer",this,[]{QProcess::startDetached("systemctl",{"reboot"});});m.exec(QPoint(width()/2,height()-55));}
    void showExplorer(){
        auto*d=new QDialog(this);d->setWindowTitle("Explorateur de fichiers");d->resize(850,560);
        auto*l=new QVBoxLayout(d);auto*model=new QFileSystemModel(d);model->setRootPath(HOME);
        auto*tree=new QTreeView(d);tree->setModel(model);tree->setRootIndex(model->index(HOME));tree->setColumnWidth(0,360);l->addWidget(tree);
        auto*buttons=new QHBoxLayout;auto*home=new QPushButton("Accueil",d);auto*trash=new QPushButton("Corbeille",d);buttons->addWidget(home);buttons->addWidget(trash);l->addLayout(buttons);
        connect(home,&QPushButton::clicked,d,[=]{tree->setRootIndex(model->index(HOME));});
        connect(trash,&QPushButton::clicked,d,[=]{QDir().mkpath(HOME+"/.local/share/Trash/files");tree->setRootIndex(model->index(HOME+"/.local/share/Trash/files"));});
        d->exec();
    }
    void showSettings(){
        QDialog d(this);d.setWindowTitle("Paramètres GeniOS");d.resize(680,500);auto*l=new QGridLayout(&d);
        const QStringList items={"Applications et jeux","Système et mémoire","Langue","Son","Écrans","Réseau et Wi-Fi","Bluetooth et appareils","Partage","Manette et jeu","GPU et performances","Polices et apparence","À propos"};
        int n=0;for(const auto &name:items){auto*b=new QPushButton(name,&d);l->addWidget(b,n/3,n%3);++n;connect(b,&QPushButton::clicked,&d,[&,name]{if(name=="Polices et apparence"){chooseWallpaper();return;}QMessageBox::information(&d,name,"Panneau en cours d’intégration au bureau Qt.");});}
        d.exec();
    }
    void chooseWallpaper(){
        QDialog d(this);d.setWindowTitle("Changer le fond d’écran");d.resize(760,520);auto*l=new QVBoxLayout(&d);
        auto*area=new QScrollArea(&d);auto*grid=new QWidget;auto*g=new QGridLayout(grid);g->setSpacing(10);QDir dir(WALLPAPERS);auto files=dir.entryInfoList({"*.png","*.jpg","*.jpeg","*.webp"},QDir::Files);
        QString selected;int i=0;for(const auto &f:files){auto*b=new QPushButton;QPixmap pm(f.absoluteFilePath());b->setIcon(QIcon(pm.scaled(160,100,Qt::KeepAspectRatioByExpanding,Qt::SmoothTransformation)));b->setIconSize(QSize(160,100));b->setFixedSize(170,110);g->addWidget(b,i/4,i%4);connect(b,&QPushButton::clicked,&d,[&,path=f.absoluteFilePath()]{selected=path;});++i;}
        area->setWidget(grid);area->setWidgetResizable(true);l->addWidget(area);auto*apply=new QPushButton("Appliquer",&d);l->addWidget(apply);connect(apply,&QPushButton::clicked,&d,[&]{if(!selected.isEmpty()){wallpaper=QPixmap(selected);QDir().mkpath("/opt/genios/Settings");QFile config("/opt/genios/Settings/wallpaper.path");if(config.open(QIODevice::WriteOnly|QIODevice::Text)){config.write(selected.toUtf8());config.write("\\n");}update();}d.accept();});d.exec();
    }
};
int main(int argc,char**argv){QApplication app(argc,argv);QApplication::setApplicationName("GeniOS Nebula");NebulaDesktop desktop;desktop.showFullScreen();qInfo().noquote()<<"[GENIOS_DESKTOP_CPP] Qt interface visible";return app.exec();}
#include "main.moc"
