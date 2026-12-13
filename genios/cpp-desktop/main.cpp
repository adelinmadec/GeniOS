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
#include <QGroupBox>
#include <QScrollBar>
#include <QSysInfo>
#include <QStorageInfo>
#include <QCheckBox>
#include <QLineEdit>
#include <QFormLayout>
#include <QListWidget>
#include <QComboBox>

static const QString ICONS="/usr/share/genios/icons";
static const QString WALLPAPERS="/usr/share/genios/wallpapers";
static const QString HOME=QDir::homePath();
static QString wallpaperConfigPath(){ return QStandardPaths::writableLocation(QStandardPaths::AppConfigLocation)+"/wallpaper.path"; }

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
        QFile config(wallpaperConfigPath());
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
        QDialog dialog(this);
        dialog.setWindowTitle("Paramètres GeniOS");
        dialog.resize(980,650);
        auto *outer=new QVBoxLayout(&dialog);
        auto *title=new QLabel("Paramètres"); title->setStyleSheet("font-size:26px;font-weight:600;color:#e6f2ff;");
        outer->addWidget(title);
        auto *search=new QLineEdit; search->setPlaceholderText("Rechercher un paramètre…"); outer->addWidget(search);
        auto *body=new QHBoxLayout; outer->addLayout(body,1);
        auto *categories=new QListWidget; categories->setMinimumWidth(245); categories->setStyleSheet("QListWidget::item{padding:10px;border-radius:7px;} QListWidget::item:selected{background:#16466a;color:white;}");
        auto *right=new QWidget; auto *page=new QVBoxLayout(right); page->setAlignment(Qt::AlignTop);
        auto *pageTitle=new QLabel; pageTitle->setStyleSheet("font-size:21px;font-weight:600;");
        auto *description=new QLabel; description->setWordWrap(true); description->setStyleSheet("color:#a9bfd4;font-size:13px;");
        page->addWidget(pageTitle); page->addWidget(description);
        auto *actions=new QGridLayout; page->addLayout(actions); page->addStretch();
        auto *scroll=new QScrollArea;scroll->setWidgetResizable(true);scroll->setWidget(right);body->addWidget(categories);body->addWidget(scroll,1);
        struct Setting {QString name,desc;QStringList actions;};
        const QList<Setting> entries={
            {"Système","Informations de l’appareil, stockage, affichage, alimentation et composants.",{"À propos de GeniOS","Stockage","Écran","Alimentation et batterie","Multitâche","Composants matériels"}},
            {"Bluetooth et appareils","Gérer les périphériques connectés, Bluetooth, imprimantes, souris, clavier et USB.",{"Bluetooth","Imprimantes","Souris et pavé tactile","Clavier","USB et périphériques"}},
            {"Réseau et Internet","Wi-Fi, Ethernet, VPN, partage de connexion et état réseau.",{"Wi-Fi et Ethernet","VPN","Point d’accès et partage","Proxy","État du réseau"}},
            {"Personnalisation","Arrière-plan, couleurs, thème, écran de verrouillage, polices et barre des tâches.",{"Arrière-plan","Couleurs et thème","Écran de verrouillage","Polices","Barre des tâches","Icônes du bureau"}},
            {"Applications","Applications installées, applications par défaut, fonctionnalités et démarrage.",{"Applications installées","Applications par défaut","Applications au démarrage","Fonctionnalités facultatives","Gestionnaire MDC"}},
            {"Comptes","Comptes locaux, connexion, mots de passe et options de session.",{"Vos informations","Comptes et utilisateurs","Options de connexion","Verrouillage dynamique","Accès professionnel"}},
            {"Heure et langue","Date, heure, fuseau horaire, langue, région et clavier.",{"Date et heure","Langue et région","Clavier et méthodes de saisie","Voix"}},
            {"Jeux","Manettes, périphériques de jeu, performances et fonctions gaming.",{"Manette et contrôleurs","Mode jeu","Performances graphiques","Captures et enregistrement"}},
            {"Accessibilité","Affichage, contraste, taille du texte, clavier, souris et audio.",{"Taille du texte","Loupe et zoom","Contraste et couleurs","Clavier accessible","Souris et pointeur","Audio et sous-titres"}},
            {"Confidentialité et sécurité","Permissions, pare-feu, mises à jour de sécurité et protections.",{"Permissions des applications","Pare-feu","Confidentialité","Sécurité du système","Journaux système"}},
            {"Mise à jour et maintenance","Mises à jour, sauvegarde, restauration, dépannage et récupération.",{"Mises à jour système","Sauvegarde","Récupération","Dépannage","Journaux et diagnostics"}},
            {"Son","Périphériques de sortie/entrée, volume, notifications et sons système.",{"Sortie audio","Entrée audio","Volume des applications","Sons système"}},
            {"À propos","Version du système, noyau, architecture et informations matérielles.",{"Informations système","Licence et composants open source"}}
        };
        for(const auto &entry:entries) categories->addItem(entry.name);
        auto launch=[this](const QString &name){
            QString program,args;
            if(name=="Wi-Fi et Ethernet"||name=="VPN"||name=="Proxy"||name=="État du réseau"){program="nm-connection-editor";}
            else if(name=="Bluetooth"){program="blueman-manager";}
            else if(name=="Imprimantes"){program="system-config-printer";}
            else if(name=="Souris et pavé tactile"||name=="Clavier"){program="gnome-control-center";args="keyboard";}
            else if(name=="Sortie audio"||name=="Entrée audio"||name=="Volume des applications"){program="pavucontrol";}
            else if(name=="Applications installées"||name=="Gestionnaire MDC"){program="genios-app-manager";}
            else if(name=="Mises à jour système"){program="genios-updater";}
            else if(name=="Date et heure"){program="timedatectl";args="status";}
            else if(name=="Pare-feu"){program="firewall-config";}
            else if(name=="Gestionnaire de tâches"||name=="Processus"){program="xfce4-taskmanager";}
            else if(name=="Stockage"){program="thunar";args=QStandardPaths::writableLocation(QStandardPaths::HomeLocation);}
            else if(name=="Terminal"){program="xterm";}
            if(!program.isEmpty()){
                QStringList arguments=args.isEmpty()?QStringList{}:args.split(' ');
                if(!QProcess::startDetached(program,arguments))
                    QMessageBox::information(this,name,"L’outil système « "+program+" » n’est pas installé dans cette image GeniOS.");
                return;
            }
            if(name=="Arrière-plan"){chooseWallpaper();return;}
            if(name=="Informations système"||name=="À propos de GeniOS"){
                QMessageBox::information(this,"À propos de GeniOS",
                    "GeniOS Nebula — Bureau C++ / Qt 6\nVersion : "+QSysInfo::prettyProductName()+
                    "\nNoyau : "+QSysInfo::kernelVersion()+"\nArchitecture : "+QSysInfo::currentCpuArchitecture()+
                    "\nQt : "+qVersion()+"\nNom d’hôte : "+QSysInfo::machineHostName());return;
            }
            if(name=="Composants matériels"){
                QString info="Processeur : "+QSysInfo::currentCpuArchitecture()+"\nNoyau : "+QSysInfo::kernelVersion()+"\n";
                for(const auto &s:QStorageInfo::mountedVolumes()) if(s.isValid()&&s.isReady())
                    info+=s.rootPath()+" — "+QString::number(s.bytesAvailable()/1024/1024)+" Mo libres\n";
                QMessageBox::information(this,"Composants matériels",info);return;
            }
            if(name=="Écran"){
                QString output;QProcess p;p.start("xrandr",{"--query"});p.waitForFinished(1500);output=QString::fromLocal8Bit(p.readAllStandardOutput());
                if(output.isEmpty()) output="Informations d’écran indisponibles (xrandr absent ou serveur graphique non compatible).";
                QMessageBox::information(this,"Écran",output);return;
            }
            if(name=="Alimentation et batterie"){
                QString out;QProcess p;p.start("sh",{"-c","for f in /sys/class/power_supply/*; do [ -r \"$f/capacity\" ] && echo \"$(basename \"$f\"): $(cat \"$f/capacity\")%\"; done; command -v upower >/dev/null && upower -e | head"});p.waitForFinished(1500);out=QString::fromLocal8Bit(p.readAllStandardOutput());
                QMessageBox::information(this,"Alimentation",out.isEmpty()?"Aucune batterie détectée ou informations indisponibles.":out);return;
            }
            QMessageBox::information(this,name,"Cette page est prévue dans les paramètres GeniOS. Le panneau natif correspondant sera activé lorsque le service système nécessaire sera intégré.");
        };
        auto showPage=[&](int index){
            if(index<0||index>=entries.size()) return;
            const auto entry=entries[index];pageTitle->setText(entry.name);description->setText(entry.desc);
            while(QLayoutItem *item=actions->takeAt(0)){if(item->widget())delete item->widget();delete item;}
            int i=0;for(const QString &action:entry.actions){
                auto *button=new QPushButton(action);button->setMinimumHeight(54);
                actions->addWidget(button,i/2,i%2);++i;
                QObject::connect(button,&QPushButton::clicked,&dialog,[&,action]{launch(action);});
            }
        };
        QObject::connect(categories,&QListWidget::currentRowChanged,&dialog,showPage);
        QObject::connect(search,&QLineEdit::textChanged,&dialog,[&](const QString &query){
            for(int i=0;i<categories->count();++i){auto *item=categories->item(i);item->setHidden(!query.isEmpty()&&!item->text().contains(query,Qt::CaseInsensitive));}
        });
        categories->setCurrentRow(0);
        dialog.exec();
    }
    void chooseWallpaper(){
        QDialog d(this);d.setWindowTitle("Changer le fond d’écran");d.resize(760,520);auto*l=new QVBoxLayout(&d);
        auto*area=new QScrollArea(&d);auto*grid=new QWidget;auto*g=new QGridLayout(grid);g->setSpacing(10);QDir dir(WALLPAPERS);auto files=dir.entryInfoList({"*.png","*.jpg","*.jpeg","*.webp"},QDir::Files);
        QString selected;int i=0;for(const auto &f:files){auto*b=new QPushButton;QPixmap pm(f.absoluteFilePath());b->setIcon(QIcon(pm.scaled(160,100,Qt::KeepAspectRatioByExpanding,Qt::SmoothTransformation)));b->setIconSize(QSize(160,100));b->setFixedSize(170,110);g->addWidget(b,i/4,i%4);connect(b,&QPushButton::clicked,&d,[&,path=f.absoluteFilePath()]{selected=path;});++i;}
        area->setWidget(grid);area->setWidgetResizable(true);l->addWidget(area);auto*apply=new QPushButton("Appliquer",&d);l->addWidget(apply);connect(apply,&QPushButton::clicked,&d,[&]{if(!selected.isEmpty()){wallpaper=QPixmap(selected);QDir().mkpath(QStandardPaths::writableLocation(QStandardPaths::AppConfigLocation));QFile config(wallpaperConfigPath());if(config.open(QIODevice::WriteOnly|QIODevice::Text)){config.write(selected.toUtf8());config.write("\n");}update();}d.accept();});d.exec();
    }
};
int main(int argc,char**argv){QApplication app(argc,argv);QApplication::setApplicationName("GeniOS Nebula");NebulaDesktop desktop;desktop.showFullScreen();qInfo().noquote()<<"[GENIOS_DESKTOP_CPP] Qt interface visible";return app.exec();}
#include "main.moc"
