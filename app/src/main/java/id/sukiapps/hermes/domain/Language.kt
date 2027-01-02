package id.sukiapps.hermes.domain

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Code89 item 25: 8 bahasa — Indonesia, English, Hindi, Mandarin,
 * Spanyol, Arab (RTL), Portugis, Prancis. Persisten, state Compose.
 * String belum ada di kamus: fallback Indonesia (jujur, tidak
 * mengarang). Cakupan kamus UI utama; audit di laporan code89.
 */
object Language {
    val CODES = listOf("id","en","hi","zh","es","ar","pt","fr")
    val NAMES = mapOf("id" to "Indonesia","en" to "English",
        "hi" to "हिन्दी","zh" to "中文","es" to "Español",
        "ar" to "العربية","pt" to "Português","fr" to "Français")
    var code by mutableStateOf("id")
        private set
    val isEnglish: Boolean get() = code == "en"
    val isHindi: Boolean get() = code == "hi"
    val isRtl: Boolean get() = code == "ar"

    fun init(ctx: Context) {
        code = ctx.getSharedPreferences("hermes_lang", Context.MODE_PRIVATE)
            .getString("lang", "id") ?: "id"
        if (code !in CODES) code = "id"
    }
    fun set(ctx: Context, newCode: String) {
        code = if (newCode in CODES) newCode else "id"
        ctx.getSharedPreferences("hermes_lang", Context.MODE_PRIVATE)
            .edit().putString("lang", code).apply()
    }
    fun next(): String =
        CODES[(CODES.indexOf(code) + 1) % CODES.size]

    fun t(id: String, en: String, hi: String = id): String =
        when (code) {
            "id" -> id
            "en" -> en
            "hi" -> hi
            else -> tr(id)
        }

    /** Terjemahkan string UI Indonesia via kamus; fallback Indonesia. */
    fun tr(idText: String): String {
        if (code == "id") return idText
        val row = DICT[idText] ?: return idText
        val idx = listOf("en","hi","zh","es","ar","pt","fr")
            .indexOf(code)
        return if (idx >= 0) row[idx] else idText
    }

    private val DICT: Map<String, List<String>> = mapOf(
        "Pengaturan" to listOf("Settings","सेटिंग्स","设置","Ajustes","الإعدادات","Configurações","Paramètres"),
        "Kabar" to listOf("News","समाचार","新闻","Noticias","الأخبار","Notícias","Actualités"),
        "Ide" to listOf("Ideas","विचार","想法","Ideas","الأفكار","Ideias","Idées"),
        "Sasaran" to listOf("Goals","लक्ष्य","目标","Objetivos","الأهداف","Metas","Objectifs"),
        "Konektor" to listOf("Connectors","कनेक्टर","连接器","Conectores","الموصلات","Conectores","Connecteurs"),
        "Model & API" to listOf("Model & API","मॉडल और API","模型与 API","Modelo y API","النموذج وAPI","Modelo e API","Modèle et API"),
        "Dompet" to listOf("Wallet","वॉलेट","钱包","Cartera","المحفظة","Carteira","Portefeuille"),
        "Izin" to listOf("Permissions","अनुमतियाँ","权限","Permisos","الأذونات","Permissões","Autorisations"),
        "Perangkat" to listOf("Device","डिवाइस","设备","Dispositivo","الجهاز","Dispositivo","Appareil"),
        "Notifikasi" to listOf("Notifications","सूचनाएँ","通知","Notificaciones","الإشعارات","Notificações","Notifications"),
        "Tampilan" to listOf("Appearance","दिखावट","外观","Apariencia","المظهر","Aparência","Apparence"),
        "Kunci aplikasi" to listOf("App lock","ऐप लॉक","应用锁","Bloqueo de app","قفل التطبيق","Bloqueio do app","Verrouillage"),
        "Kontrol data" to listOf("Data control","डेटा नियंत्रण","数据控制","Control de datos","التحكم بالبيانات","Controle de dados","Contrôle des données"),
        "Bantuan & dukungan" to listOf("Help & support","सहायता","帮助与支持","Ayuda y soporte","المساعدة والدعم","Ajuda e suporte","Aide et support"),
        "Pembaruan aplikasi" to listOf("App update","ऐप अपडेट","应用更新","Actualización","تحديث التطبيق","Atualização","Mise à jour"),
        "Info hukum" to listOf("Legal info","कानूनी जानकारी","法律信息","Info legal","معلومات قانونية","Info legal","Infos légales"),
        "Akun" to listOf("Account","खाता","账户","Cuenta","الحساب","Conta","Compte"),
        "Logout" to listOf("Log out","लॉग आउट","退出登录","Cerrar sesión","تسجيل الخروج","Sair","Se déconnecter"),
        "Kembali" to listOf("Back","वापस","返回","Atrás","رجوع","Voltar","Retour"),
        "Tutup" to listOf("Close","बंद करें","关闭","Cerrar","إغلاق","Fechar","Fermer"),
        "Batal" to listOf("Cancel","रद्द करें","取消","Cancelar","إلغاء","Cancelar","Annuler"),
        "Simpan" to listOf("Save","सहेजें","保存","Guardar","حفظ","Salvar","Enregistrer"),
        "Hapus" to listOf("Delete","हटाएँ","删除","Eliminar","حذف","Excluir","Supprimer"),
        "Tambah file" to listOf("Add file","फ़ाइल जोड़ें","添加文件","Añadir archivo","إضافة ملف","Adicionar arquivo","Ajouter un fichier"),
        "Belum ada file" to listOf("No files yet","अभी कोई फ़ाइल नहीं","暂无文件","Aún no hay archivos","لا توجد ملفات بعد","Nenhum arquivo ainda","Aucun fichier"),
        "Artefak" to listOf("Artifacts","आर्टिफैक्ट","工件","Artefactos","الملفات","Artefatos","Artefacts"),
        "Media" to listOf("Media","मीडिया","媒体","Medios","الوسائط","Mídia","Médias"),
        "Buka" to listOf("Open","खोलें","打开","Abrir","فتح","Abrir","Ouvrir"),
        "Bagikan" to listOf("Share","साझा करें","分享","Compartir","مشاركة","Compartilhar","Partager"),
        "Unduh" to listOf("Download","डाउनलोड","下载","Descargar","تنزيل","Baixar","Télécharger"),
        "Salin" to listOf("Copy","कॉपी","复制","Copiar","نسخ","Copiar","Copier"),
        "Tes" to listOf("Test","परीक्षण","测试","Probar","اختبار","Testar","Tester"),
        "Hubungkan" to listOf("Connect","कनेक्ट करें","连接","Conectar","اتصال","Conectar","Connecter"),
        "Kelola" to listOf("Manage","प्रबंधित करें","管理","Gestionar","إدارة","Gerenciar","Gérer"),
        "Putus" to listOf("Disconnect","डिस्कनेक्ट","断开","Desconectar","قطع الاتصال","Desconectar","Déconnecter"),
        "Terhubung" to listOf("Connected","कनेक्टेड","已连接","Conectado","متصل","Conectado","Connecté"),
        "Belum terhubung" to listOf("Not connected","कनेक्ट नहीं","未连接","No conectado","غير متصل","Não conectado","Non connecté"),
        "Buat ide" to listOf("Create idea","विचार बनाएँ","创建想法","Crear idea","إنشاء فكرة","Criar ideia","Créer une idée"),
        "Belum ada ide" to listOf("No ideas yet","अभी कोई विचार नहीं","暂无想法","Aún no hay ideas","لا توجد أفكار بعد","Nenhuma ideia ainda","Aucune idée"),
        "Buat dari obrolan" to listOf("Create from chat","चैट से बनाएँ","从聊天创建","Crear desde el chat","إنشاء من المحادثة","Criar do chat","Créer depuis le chat"),
        "Tambah ide" to listOf("Add idea","विचार जोड़ें","添加想法","Añadir idea","إضافة فكرة","Adicionar ideia","Ajouter une idée"),
        "Cari kabar…" to listOf("Search news…","समाचार खोजें…","搜索新闻…","Buscar noticias…","ابحث في الأخبار…","Buscar notícias…","Rechercher…"),
        "Muat ulang" to listOf("Reload","फिर लोड करें","重新加载","Recargar","إعادة التحميل","Recarregar","Recharger"),
        "Tulis pesan…" to listOf("Write a message…","संदेश लिखें…","写消息…","Escribe un mensaje…","اكتب رسالة…","Escreva uma mensagem…","Écrire un message…"),
        "Kode Referral" to listOf("Referral Code","रेफरल कोड","推荐码","Código de referido","رمز الإحالة","Código de indicação","Code de parrainage"),
        "Tukarkan" to listOf("Redeem","भुनाएँ","兑换","Canjear","استبدال","Resgatar","Échanger"),
        "Tukarkan kode" to listOf("Redeem code","कोड भुनाएँ","兑换码","Canjear código","استبدال الرمز","Resgatar código","Échanger le code"),
        "Fitur" to listOf("Features","सुविधाएँ","功能","Funciones","الميزات","Recursos","Fonctionnalités"),
        "Dukung & komunitas" to listOf("Support & community","समर्थन और समुदाय","支持与社区","Apoyo y comunidad","الدعم والمجتمع","Apoio e comunidade","Soutien et communauté"),
        "Edit nama" to listOf("Edit name","नाम बदलें","编辑名称","Editar nombre","تعديل الاسم","Editar nome","Modifier le nom"),
        "Ubah avatar" to listOf("Change avatar","अवतार बदलें","更换头像","Cambiar avatar","تغيير الصورة","Alterar avatar","Changer avatar"),
        "Reset profil" to listOf("Reset profile","प्रोफ़ाइल रीसेट","重置资料","Restablecer perfil","إعادة تعيين الملف","Redefinir perfil","Réinitialiser"),
        "Layar Agen" to listOf("Agent Screen","एजेंट स्क्रीन","智能体界面","Pantalla del agente","شاشة الوكيل","Tela do agente","Écran agent"),
        "Jaringan Agent" to listOf("Agent Network","एजेंट नेटवर्क","智能体网络","Red de agentes","شبكة الوكلاء","Rede de agentes","Réseau d'agents"),
        "Bahasa / Language" to listOf("Language","भाषा","语言","Idioma","اللغة","Idioma","Langue"),
        "Penyimpanan kredensial aman" to listOf("Secure credential storage","सुरक्षित क्रेडेंशियल","安全凭据存储","Credenciales seguras","تخزين آمن لبيانات الاعتماد","Credenciais seguras","Identifiants sécurisés"),
        "Saluran pengiriman pesan" to listOf("Message channels","संदेश चैनल","消息渠道","Canales de mensajes","قنوات الرسائل","Canais de mensagens","Canaux de messages"),
        "Atur sebagai asisten default" to listOf("Set as default assistant","डिफ़ॉल्ट सहायक बनाएँ","设为默认助手","Asistente predeterminado","تعيين كمساعد افتراضي","Assistente padrão","Assistant par défaut"),
        "Tambahkan ke layar beranda" to listOf("Add to home screen","होम स्क्रीन पर जोड़ें","添加到主屏幕","Añadir a inicio","إضافة إلى الشاشة الرئيسية","Adicionar à tela inicial","Ajouter à l'accueil"),
        "Laporkan masalah" to listOf("Report a problem","समस्या रिपोर्ट करें","报告问题","Informar un problema","الإبلاغ عن مشكلة","Relatar problema","Signaler un problème"),
        "Akun Anda" to listOf("Your account","आपका खाता","您的账户","Tu cuenta","حسابك","Sua conta","Votre compte"),
        "Kata sandi, keamanan, detail pribadi" to listOf("Password, security, personal details","पासवर्ड, सुरक्षा, विवरण","密码、安全、个人详情","Contraseña, seguridad, datos","كلمة المرور والأمان والتفاصيل","Senha, segurança, dados","Mot de passe, sécurité, détails"),
        "Migrasi data (tes88 → code89)" to listOf("Data migration (tes88 → code89)","डेटा माइग्रेशन","数据迁移","Migración de datos","ترحيل البيانات","Migração de dados","Migration des données"),
        "Ekspor terenkripsi" to listOf("Encrypted export","एन्क्रिप्टेड निर्यात","加密导出","Exportar cifrado","تصدير مشفر","Exportar criptografado","Export chiffré"),
        "Impor migrasi" to listOf("Import migration","माइग्रेशन आयात","导入迁移","Importar migración","استيراد الترحيل","Importar migração","Importer la migration"),
        "Rollback" to listOf("Rollback","रोलबैक","回滚","Revertir","استرجاع","Reverter","Retour arrière"),
        "Coba lagi" to listOf("Try again","फिर प्रयास करें","重试","Reintentar","حاول مجددًا","Tentar de novo","Réessayer"),
        "Lihat" to listOf("View","देखें","查看","Ver","عرض","Ver","Voir"),
        "Lipat" to listOf("Collapse","समेटें","收起","Contraer","طي","Recolher","Replier"),
        "Checkpoint" to listOf("Checkpoint","चेकपॉइंट","检查点","Punto de control","نقطة حفظ","Checkpoint","Point de contrôle"),
        "Prioritas" to listOf("Priority","प्राथमिकता","优先","Prioridad","أولوية","Prioridade","Priorité"),
        "Naik" to listOf("Up","ऊपर","上移","Subir","أعلى","Subir","Monter"),
        "Turun" to listOf("Down","नीचे","下移","Bajar","أسفل","Descer","Descendre"),
        "Jalankan" to listOf("Run","चलाएँ","运行","Ejecutar","تشغيل","Executar","Exécuter")
,
        "Tolak" to listOf("Reject","अस्वीकार","拒绝","Rechazar","رفض","Rejeitar","Refuser"),
        "Kirim ke chat" to listOf("Send to chat","चैट पर भेजें","发送到聊天","Enviar al chat","إرسال إلى المحادثة","Enviar ao chat","Envoyer au chat"),
        "Judul" to listOf("Title","शीर्षक","标题","Título","العنوان","Título","Titre"),
        "Setujui" to listOf("Approve","स्वीकृत करें","批准","Aprobar","موافقة","Aprovar","Approuver"),
        "Pilih model" to listOf("Choose model","मॉडल चुनें","选择模型","Elegir modelo","اختر النموذج","Escolher modelo","Choisir le modèle"),
        "Matikan" to listOf("Turn off","बंद करें","关闭","Apagar","إيقاف","Desligar","Éteindre"),
        "Nyalakan" to listOf("Turn on","चालू करें","开启","Encender","تشغيل","Ligar","Allumer"),
        "Aktivitas" to listOf("Activity","गतिविधि","活动","Actividad","النشاط","Atividade","Activité"),
        "← Kembali" to listOf("← Back","← वापस","← 返回","← Atrás","← رجوع","← Voltar","← Retour"),
        "Salin kode" to listOf("Copy code","कोड कॉपी करें","复制代码","Copiar código","نسخ الرمز","Copiar código","Copier le code"),
        "Riwayat Izin" to listOf("Permission history","अनुमति इतिहास","权限历史","Historial de permisos","سجل الأذونات","Histórico de permissões","Historique des autorisations"),
        "Minta Fitur" to listOf("Request feature","सुविधा अनुरोध","请求功能","Solicitar función","طلب ميزة","Solicitar recurso","Demander une fonction"),
        "Izinkan" to listOf("Allow","अनुमति दें","允许","Permitir","سماح","Permitir","Autoriser"),
        "Ganti nama" to listOf("Rename","नाम बदलें","重命名","Renombrar","إعادة تسمية","Renomear","Renommer"),
        "Cari percakapan…" to listOf("Search conversations…","वार्तालाप खोजें…","搜索对话…","Buscar conversaciones…","ابحث في المحادثات…","Buscar conversas…","Rechercher…"),
        "Aktif" to listOf("Active","सक्रिय","活跃","Activo","نشط","Ativo","Actif"),
        "Aksi" to listOf("Actions","कार्रवाई","操作","Acciones","إجراءات","Ações","Actions"),
        "Obrolan yang diarsipkan" to listOf("Archived chats","संग्रहीत चैट","已归档聊天","Chats archivados","المحادثات المؤرشفة","Chats arquivados","Discussions archivées"),
        "Ambil dari web" to listOf("Fetch from web","वेब से लें","从网络获取","Obtener de la web","جلب من الويب","Buscar da web","Récupérer du web"),
        "Galeri foto" to listOf("Photo gallery","फ़ोटो गैलरी","照片库","Galería de fotos","معرض الصور","Galeria de fotos","Galerie photo"),
        "Kamera" to listOf("Camera","कैमरा","相机","Cámara","الكاميرا","Câmera","Caméra"),
        "File / dokumen" to listOf("File / document","फ़ाइल / दस्तावेज़","文件/文档","Archivo / documento","ملف / مستند","Arquivo / documento","Fichier / document"),
        "Video" to listOf("Video","वीडियो","视频","Video","فيديو","Vídeo","Vidéo"),
        "Rekam suara" to listOf("Record voice","आवाज़ रिकॉर्ड करें","录音","Grabar voz","تسجيل الصوت","Gravar voz","Enregistrer la voix"),
        "Lampiran & aksi" to listOf("Attachments & actions","अटैचमेंट और कार्रवाई","附件与操作","Adjuntos y acciones","المرفقات والإجراءات","Anexos e ações","Pièces jointes et actions"),
        "Hapus file?" to listOf("Delete file?","फ़ाइल हटाएँ?","删除文件？","¿Eliminar archivo?","حذف الملف؟","Excluir arquivo?","Supprimer le fichier ?"),
        "Tambah" to listOf("Add","जोड़ें","添加","Añadir","إضافة","Adicionar","Ajouter"),
        "Ubah" to listOf("Change","बदलें","更改","Cambiar","تغيير","Alterar","Changer"),
        "Selesai" to listOf("Done","पूर्ण","完成","Listo","تم","Concluído","Terminé"),
        "Lanjut" to listOf("Continue","जारी रखें","继续","Continuar","متابعة","Continuar","Continuer"),
        "Berhenti" to listOf("Stop","रोकें","停止","Detener","إيقاف","Parar","Arrêter"),
        "Kirim" to listOf("Send","भेजें","发送","Enviar","إرسال","Enviar","Envoyer"),
        "Edit profil" to listOf("Edit profile","प्रोफ़ाइल संपादित करें","编辑资料","Editar perfil","تعديل الملف الشخصي","Editar perfil","Modifier le profil"),
        "Riwayat percakapan" to listOf("Chat history","चैट इतिहास","聊天记录","Historial de chat","سجل المحادثات","Histórico de conversas","Historique des discussions"),
        "Fitur edisi Developer" to listOf("Developer edition feature","डेवलपर संस्करण सुविधा","开发者版功能","Función de la edición Developer","ميزة إصدار المطور","Recurso da edição Developer","Fonction de l'édition Developer"),
        "Avatar bawaan" to listOf("Default avatar","डिफ़ॉल्ट अवतार","默认头像","Avatar predeterminado","الصورة الافتراضية","Avatar padrão","Avatar par défaut"),
        "Ganti avatar" to listOf("Change avatar","अवतार बदलें","更换头像","Cambiar avatar","تغيير الصورة","Trocar avatar","Changer d'avatar"),
        "Cabut" to listOf("Revoke","रद्द करें","撤销","Revocar","إلغاء","Revogar","Révoquer"),
        "Jiwa Hermes" to listOf("Hermes Soul","Hermes आत्मा","Hermes 灵魂","Alma de Hermes","روح Hermes","Alma do Hermes","Âme d'Hermes"),
        "Ya, hapus" to listOf("Yes, delete","हाँ, हटाएँ","是的，删除","Sí, eliminar","نعم، احذف","Sim, excluir","Oui, supprimer"),
        "Server" to listOf("Server","सर्वर","服务器","Servidor","الخادم","Servidor","Serveur"),
        "Kuota AI" to listOf("AI quota","AI कोटा","AI 配额","Cuota de IA","حصة الذكاء الاصطناعي","Cota de IA","Quota IA"),
        "Tambah pengingat" to listOf("Add reminder","रिमाइंडर जोड़ें","添加提醒","Añadir recordatorio","إضافة تذكير","Adicionar lembrete","Ajouter un rappel"),
        "Edit" to listOf("Edit","संपादित करें","编辑","Editar","تعديل","Editar","Modifier"),
        "Hapus pengingat?" to listOf("Delete reminder?","रिमाइंडर हटाएँ?","删除提醒？","¿Eliminar recordatorio?","حذف التذكير؟","Excluir lembrete?","Supprimer le rappel ?"),
        "Semua File Agent" to listOf("All Agent Files","सभी एजेंट फ़ाइलें","所有 Agent 文件","Todos los archivos del agente","جميع ملفات الوكيل","Todos os arquivos do agente","Tous les fichiers de l'agent"),
        "Nama tampilan" to listOf("Display name","प्रदर्शन नाम","显示名称","Nombre visible","الاسم المعروض","Nome de exibição","Nom affiché"),
        "Status default" to listOf("Default status","डिफ़ॉल्ट स्थिति","默认状态","Estado predeterminado","الحالة الافتراضية","Status padrão","Statut par défaut"),
        "Kembalikan" to listOf("Restore","पुनर्स्थापित करें","恢复","Restaurar","استعادة","Restaurar","Restaurer"),
        "Kembalikan versi?" to listOf("Restore version?","संस्करण पुनर्स्थापित करें?","恢复版本？","¿Restaurar versión?","استعادة الإصدار؟","Restaurar versão?","Restaurer la version ?"),
        "Fitur berikutnya" to listOf("Next feature","अगली सुविधा","下一个功能","Siguiente función","الميزة التالية","Próximo recurso","Fonction suivante"),
        "Pakai" to listOf("Use","उपयोग करें","使用","Usar","استخدم","Usar","Utiliser"),
        "Katalog otak offline" to listOf("Offline brain catalog","ऑफ़लाइन मस्तिष्क सूची","离线大脑目录","Catálogo de cerebro sin conexión","كتالوج العقل دون اتصال","Catálogo de cérebro offline","Catalogue de cerveau hors ligne"),
        "Aktifkan" to listOf("Activate","सक्रिय करें","激活","Activar","تفعيل","Ativar","Activer"),
        "Ambil" to listOf("Take","लें","获取","Tomar","خذ","Pegar","Prendre"),
        "Baca" to listOf("Read","पढ़ें","阅读","Leer","اقرأ","Ler","Lire"),
        "Balas" to listOf("Reply","जवाब दें","回复","Responder","رد","Responder","Répondre"),
        "Batalkan" to listOf("Cancel","रद्द करें","取消","Cancelar","إلغاء","Cancelar","Annuler"),
        "Batalkan balasan" to listOf("Cancel reply","जवाब रद्द करें","取消回复","Cancelar respuesta","إلغاء الرد","Cancelar resposta","Annuler la réponse"),
        "Arsip" to listOf("Archive","संग्रह","归档","Archivo","أرشيف","Arquivo","Archive"),
        "Analisa" to listOf("Analyze","विश्लेषण करें","分析","Analizar","تحليل","Analisar","Analyser"),
        "Cek sehat" to listOf("Health check","स्वास्थ्य जाँच","健康检查","Comprobar salud","فحص الصحة","Verificar saúde","Vérifier l'état"),
        "Pilih teks" to listOf("Select text","पाठ चुनें","选择文本","Seleccionar texto","تحديد النص","Selecionar texto","Sélectionner le texte"),
        "Buat ulang jawaban" to listOf("Regenerate answer","उत्तर फिर बनाएँ","重新生成回答","Regenerar respuesta","إعادة إنشاء الإجابة","Regerar resposta","Régénérer la réponse"),
        "Kirim hasil ke chat" to listOf("Send result to chat","परिणाम चैट में भेजें","将结果发送到聊天","Enviar resultado al chat","إرسال النتيجة إلى المحادثة","Enviar resultado ao chat","Envoyer le résultat au chat"),
        "Setujui & muat ke chat" to listOf("Approve & load to chat","स्वीकृत करें और चैट में लोड करें","批准并加载到聊天","Aprobar y cargar al chat","الموافقة والتحميل إلى المحادثة","Aprovar e carregar no chat","Approuver et charger dans le chat"),
        "Lanjutkan eksplorasi" to listOf("Continue exploring","अन्वेषण जारी रखें","继续探索","Seguir explorando","متابعة الاستكشاف","Continuar explorando","Continuer l'exploration"),
        "Avatar agen" to listOf("Agent avatar","एजेंट अवतार","Agent 头像","Avatar del agente","صورة الوكيل","Avatar do agente","Avatar de l'agent"),
        "Nama Hermes" to listOf("Hermes name","Hermes नाम","Hermes 名称","Nombre de Hermes","اسم Hermes","Nome do Hermes","Nom d'Hermes"),
        "Apps — Artefak & Media" to listOf("Apps — Artifacts & Media","ऐप्स — आर्टिफ़ैक्ट और मीडिया","应用 — 制品与媒体","Apps — Artefactos y medios","التطبيقات — القطع والوسائط","Apps — Artefatos e mídia","Apps — Artefacts et médias"),
        "Artefak dan media hasil kerja Hermes akan berkumpul di sini." to listOf("Hermes artifacts and media will gather here.","Hermes के आर्टिफ़ैक्ट और मीडिया यहाँ जमा होंगे।","Hermes 的制品和媒体将汇集在这里。","Los artefactos y medios de Hermes se reunirán aquí.","ستتجمع قطع Hermes ووسائطه هنا.","Artefatos e mídia do Hermes se reunirão aqui.","Les artefacts et médias d'Hermes se rassembleront ici."),
        "Atur ulang Hermes" to listOf("Reset Hermes","Hermes रीसेट करें","重置 Hermes","Restablecer Hermes","إعادة تعيين Hermes","Redefinir o Hermes","Réinitialiser Hermes"),
        "Atur ulang Hermes?" to listOf("Reset Hermes?","Hermes रीसेट करें?","重置 Hermes？","¿Restablecer Hermes?","إعادة تعيين Hermes؟","Redefinir o Hermes?","Réinitialiser Hermes ?"),
        "Akun platform" to listOf("Platform account","प्लेटफ़ॉर्म खाता","平台账户","Cuenta de plataforma","حساب المنصة","Conta da plataforma","Compte de plateforme"),
        "Ajak teman pakai Hermes, kode kamu di bawah." to listOf("Invite friends to Hermes, your code is below.","दोस्तों को Hermes पर आमंत्रित करें, आपका कोड नीचे है।","邀请朋友使用 Hermes，你的代码在下方。","Invita a amigos a Hermes, tu código está abajo.","ادعُ الأصدقاء إلى Hermes، رمزك بالأسفل.","Convide amigos para o Hermes, seu código está abaixo.","Invitez des amis sur Hermes, votre code est ci-dessous."),
        "Kembali ke Konektor" to listOf("Back to Connectors","कनेक्टर्स पर वापस","返回连接器","Volver a Conectores","العودة إلى الموصلات","Voltar aos Conectores","Retour aux Connecteurs"),
        "Ekspor relay (satu .txt)" to listOf("Export relay (one .txt)","रिले निर्यात करें (एक .txt)","导出中继（一个 .txt）","Exportar relay (un .txt)","تصدير الترحيل (ملف .txt واحد)","Exportar relay (um .txt)","Exporter le relais (un .txt)"),
    )
}
