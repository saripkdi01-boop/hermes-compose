package id.sukiapps.hermes.domain.tools

/**
 * Registry + validasi tools (upgrade 30 Des 2026). Murni Kotlin.
 *
 * Model TIDAK dipercaya: setiap pemanggilan tool divalidasi terhadap
 * spesifikasi terdaftar (nama, tipe, argumen wajib, batas ukuran)
 * sebelum eksekusi apa pun. Tool sensitif wajib lewat PermissionGate
 * di lapisan pemanggil — registry hanya menandai [ToolSpec.sensitive].
 * Putaran tool dibatasi [ToolLoopGuard]; hasil tool dibatasi
 * [capToolResult] agar tidak meledakkan konteks.
 */

enum class ToolParamType { STRING, NUMBER, BOOLEAN }

/** Klasifikasi risiko tool (Fase 1). WRITE/SENSITIVE wajib PermissionGate. */
enum class ToolRisk { READ_ONLY, WRITE, SENSITIVE }

/** Jejak satu pemanggilan tool untuk audit/trace UI. */
data class ToolTrace(
    val tool: String,
    val risk: ToolRisk,
    val ok: Boolean,
    val durationMs: Long,
    val detail: String = ""
)

data class ToolParam(
    val name: String,
    val type: ToolParamType = ToolParamType.STRING,
    val required: Boolean = true,
    val maxLength: Int = 2_000,
    val description: String = "",
    val minValue: Double? = null,
    val maxValue: Double? = null
)

data class ToolSpec(
    val name: String,
    val description: String,
    val params: List<ToolParam> = emptyList(),
    /** true = wajib konfirmasi user (PermissionGate) sebelum jalan. */
    val sensitive: Boolean = false,
    val risk: ToolRisk = if (sensitive) ToolRisk.SENSITIVE else ToolRisk.READ_ONLY
) {
    /** Write/sensitif tidak pernah jalan tanpa izin user. */
    val requiresGate: Boolean get() = sensitive || risk != ToolRisk.READ_ONLY
}

sealed interface ToolValidation {
    data class Ok(val spec: ToolSpec, val args: Map<String, Any?>) : ToolValidation
    data class Rejected(val errors: List<String>) : ToolValidation
}

class ToolRegistry(val specs: List<ToolSpec>) {
    private val byName: Map<String, ToolSpec>

    init {
        val nameRe = Regex("^[a-z][a-z0-9_]{1,63}$")
        for (s in specs) {
            require(nameRe.matches(s.name)) { "Nama tool tidak valid: ${s.name}" }
            require(s.params.map { it.name }.distinct().size == s.params.size) {
                "Parameter duplikat pada tool ${s.name}"
            }
        }
        require(specs.map { it.name }.distinct().size == specs.size) {
            "Nama tool duplikat di registry"
        }
        byName = specs.associateBy { it.name }
    }

    fun spec(name: String): ToolSpec? = byName[name]
    fun names(): Set<String> = byName.keys

    /**
     * Validasi satu pemanggilan dari model. Argumen tak dikenal ditolak
     * (bukan diteruskan diam-diam), tipe dicek, ukuran dibatasi.
     */
    fun validate(name: String, args: Map<String, Any?>): ToolValidation {
        val spec = byName[name]
            ?: return ToolValidation.Rejected(listOf("Tool tidak dikenal: $name"))
        val errors = ArrayList<String>()
        val known = spec.params.associateBy { it.name }
        for (key in args.keys) {
            if (key !in known) errors += "Argumen tidak dikenal untuk $name: $key"
        }
        val clean = LinkedHashMap<String, Any?>()
        for (p in spec.params) {
            val v = args[p.name]
            if (v == null) {
                if (p.required) errors += "Argumen wajib hilang: ${p.name}"
                continue
            }
            val typeOk = when (p.type) {
                ToolParamType.STRING -> v is String
                ToolParamType.NUMBER -> v is Number
                ToolParamType.BOOLEAN -> v is Boolean
            }
            if (!typeOk) {
                errors += "Tipe argumen ${p.name} salah (butuh ${p.type})"
                continue
            }
            if (v is String && v.length > p.maxLength) {
                errors += "Argumen ${p.name} terlalu panjang " +
                    "(${v.length} > ${p.maxLength} karakter)"
                continue
            }
            if (v is Number) {
                val n = v.toDouble()
                if ((p.minValue != null && n < p.minValue) ||
                    (p.maxValue != null && n > p.maxValue)
                ) {
                    errors += "Argumen ${p.name} di luar rentang " +
                        "${p.minValue}..${p.maxValue}"
                    continue
                }
            }
            clean[p.name] = v
        }
        return if (errors.isEmpty()) ToolValidation.Ok(spec, clean)
        else ToolValidation.Rejected(errors)
    }

    companion object {
        /** Registry bawaan Hermes: hanya tool baca yang aman. */
        fun hermesDefault(): ToolRegistry = ToolRegistry(
            filterForEdition(listOf(
                ToolSpec(
                    name = "web_fetch",
                    description = "Ambil isi halaman web publik sebagai teks bersitasi.",
                    params = listOf(
                        ToolParam(
                            "url", ToolParamType.STRING, required = true,
                            maxLength = 2_048,
                            description = "URL http/https publik"
                        )
                    )
                ),
                ToolSpec(
                    name = "web_search",
                    description = "Cari web lewat SearXNG lokal di HP ini; hasil berisi judul, URL sitasi, dan cuplikan. Gagal jujur bila SearXNG Termux mati.",
                    params = listOf(
                        ToolParam(
                            "query", ToolParamType.STRING, required = true,
                            maxLength = 300, description = "Kata kunci pencarian"
                        ),
                        ToolParam(
                            "limit", ToolParamType.NUMBER, required = false,
                            description = "Jumlah hasil 1-10",
                            minValue = 1.0, maxValue = 10.0
                        )
                    )
                ),
                ToolSpec(
                    name = "current_time",
                    description = "Waktu dan tanggal saat ini di perangkat beserta timezone."
                ),
                ToolSpec(
                    name = "calculator",
                    description = "Hitung ekspresi aritmetika aman (+ - * / % dan kurung).",
                    params = listOf(
                        ToolParam(
                            "expression", ToolParamType.STRING, required = true,
                            maxLength = 200,
                            description = "Contoh: (12.5 + 3) * 4"
                        )
                    )
                ),
                ToolSpec(
                    name = "memory_recall",
                    description = "Cari cuplikan relevan di memory dan file .md agent lokal Hermes.",
                    params = listOf(
                        ToolParam(
                            "query", ToolParamType.STRING, required = true,
                            maxLength = 200, description = "Kata kunci memory"
                        ),
                        ToolParam(
                            "limit", ToolParamType.NUMBER, required = false,
                            description = "Jumlah cuplikan 1-10",
                            minValue = 1.0, maxValue = 10.0
                        )
                    )
                ),
                ToolSpec(
                    name = "agent_files_list",
                    description = "Daftar file .md agent Hermes yang boleh dibaca."
                ),
                ToolSpec(
                    name = "agent_files_read",
                    description = "Baca satu file .md agent Hermes berdasarkan nama file saja.",
                    params = listOf(
                        ToolParam(
                            "name", ToolParamType.STRING, required = true,
                            maxLength = 80,
                            description = "Nama file, contoh memory.md atau todo.md"
                        )
                    )
                ),
                ToolSpec("github_repos", "Daftar repo GitHub user terhubung atau owner publik tertentu (read-only).",
                    listOf(ToolParam("owner", required=false, maxLength=100, description="Owner GitHub; kosong = repo user terhubung"),
                           ToolParam("limit", ToolParamType.NUMBER, required=false, description="1-50", minValue=1.0, maxValue=50.0))),
                ToolSpec("github_repo", "Metadata repo GitHub owner/repo (read-only).",
                    listOf(ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100))),
                ToolSpec("github_readme", "Baca README repo GitHub (read-only).",
                    listOf(ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100))),
                ToolSpec("github_tree", "Daftar file/folder repo GitHub pada path tertentu (read-only).",
                    listOf(ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("path", required=false, maxLength=500, description="Path folder; kosong=root"),
                           ToolParam("ref", required=false, maxLength=200, description="Branch/tag/commit"),
                           ToolParam("limit", ToolParamType.NUMBER, required=false, description="1-200", minValue=1.0, maxValue=200.0))),
                ToolSpec("github_file", "Baca file teks repo GitHub pada path tertentu, dipotong aman (read-only).",
                    listOf(ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("path", maxLength=500), ToolParam("ref", required=false, maxLength=200))),
                ToolSpec("github_build_status", "Status workflow run GitHub Actions terakhir (read-only).",
                    listOf(ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("limit", ToolParamType.NUMBER, required=false, description="1-20", minValue=1.0, maxValue=20.0))),
                ToolSpec("github_write_file", "Buat/update file teks GitHub. WAJIB izin user di dialog sebelum eksekusi.",
                    listOf(ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("path", maxLength=500), ToolParam("content", maxLength=60000),
                           ToolParam("message", maxLength=300), ToolParam("branch", required=false, maxLength=200)),
                    sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("github_create_branch", "Buat branch GitHub. WAJIB izin user.",
                    listOf(ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("branch", maxLength=200), ToolParam("from_ref", required=false, maxLength=200)),
                    sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("github_create_issue", "Buat issue GitHub. WAJIB izin user.",
                    listOf(ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("title", maxLength=300), ToolParam("body", required=false, maxLength=8000)),
                    sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("github_create_pr", "Buat pull request GitHub tanpa merge. WAJIB izin user.",
                    listOf(ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("title", maxLength=300), ToolParam("body", required=false, maxLength=8000),
                           ToolParam("head", maxLength=200), ToolParam("base", maxLength=200)),
                    sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("vercel_projects", "Daftar project Vercel (read-only).",
                    listOf(ToolParam("limit", ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=50.0))),
                ToolSpec("vercel_deployments", "Deployment Vercel terbaru/status (read-only).",
                    listOf(ToolParam("project_id", required=false, maxLength=200),
                           ToolParam("limit", ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=30.0))),
                ToolSpec("vercel_domains", "Domain project Vercel (read-only).",
                    listOf(ToolParam("project_id", maxLength=200))),
                ToolSpec("vercel_logs", "Log deployment Vercel terbatas (read-only).",
                    listOf(ToolParam("deployment_id", maxLength=200),
                           ToolParam("limit", ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=100.0))),
                ToolSpec("vercel_redeploy", "Redeploy Vercel satu kali. WAJIB izin user, memakai kuota deploy.",
                    listOf(ToolParam("deployment_id", maxLength=200),
                           ToolParam("project_id", required=false, maxLength=200),
                           ToolParam("name", required=false, maxLength=200)),
                    sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("vercel_promote", "Promote deployment Vercel ke production. WAJIB izin user.",
                    listOf(ToolParam("project_id", maxLength=200), ToolParam("deployment_id", maxLength=200)),
                    sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("vercel_rollback", "Rollback production Vercel ke deployment tertentu. WAJIB izin user.",
                    listOf(ToolParam("project_id", maxLength=200), ToolParam("deployment_id", maxLength=200)),
                    sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("repo_search", "Cari repo publik GitHub/GitLab/Bitbucket/Codeberg (read-only).",
                    listOf(ToolParam("host", maxLength=30, description="github|gitlab|bitbucket|codeberg"),
                           ToolParam("query", maxLength=200),
                           ToolParam("limit", ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=30.0))),
                ToolSpec("repo_info", "Metadata repo lintas host (read-only).",
                    listOf(ToolParam("host", maxLength=30), ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100))),
                ToolSpec("repo_readme", "README repo lintas host (read-only).",
                    listOf(ToolParam("host", maxLength=30), ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("ref", required=false, maxLength=200))),
                ToolSpec("repo_tree", "Daftar file/folder repo lintas host (read-only).",
                    listOf(ToolParam("host", maxLength=30), ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("path", required=false, maxLength=500), ToolParam("ref", required=false, maxLength=200),
                           ToolParam("limit", ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=200.0))),
                ToolSpec("repo_file", "Baca file teks repo lintas host, dipotong aman (read-only).",
                    listOf(ToolParam("host", maxLength=30), ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("path", maxLength=500), ToolParam("ref", required=false, maxLength=200))),
                ToolSpec("repo_refs", "Branch/commit repo lintas host (read-only). kind=branches|commits.",
                    listOf(ToolParam("host", maxLength=30), ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("kind", required=false, maxLength=20),
                           ToolParam("limit", ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=50.0))),
                ToolSpec("repo_issues", "Issue/PR-MR repo lintas host (read-only). kind=issues|pr.",
                    listOf(ToolParam("host", maxLength=30), ToolParam("owner", maxLength=100), ToolParam("repo", maxLength=100),
                           ToolParam("kind", required=false, maxLength=20),
                           ToolParam("limit", ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=50.0))),
                ToolSpec("file_info", "Info ukuran/Range file URL besar tanpa mengunduh isi.",
                    listOf(ToolParam("url", maxLength=2048))),
                ToolSpec("file_range", "Baca chunk file raksasa per offset byte via HTTP Range, maks 64KB/chunk.",
                    listOf(ToolParam("url", maxLength=2048),
                           ToolParam("offset", ToolParamType.NUMBER, required=false, minValue=0.0),
                           ToolParam("length", ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=65536.0))),
                ToolSpec("file_search", "Cari pola di file raksasa streaming per 64MB, resume via start_offset.",
                    listOf(ToolParam("url", maxLength=2048), ToolParam("pattern", maxLength=200),
                           ToolParam("start_offset", ToolParamType.NUMBER, required=false, minValue=0.0),
                           ToolParam("max_hits", ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=50.0))),
                ToolSpec("hermes_self_status", "Introspeksi diri Hermes read-only: versi, perangkat, RAM, antrean prompt, jaringan agent, tool terpasang. Tanpa secret."),
                ToolSpec("python_compile", "Compile-check kode Python tertanam (syntax saja, tanpa eksekusi).",
                    listOf(ToolParam("code", maxLength=60000))),
                ToolSpec("python_analyze", "Analisa statis Python tertanam: import/fungsi/kelas/panggilan berisiko, tanpa eksekusi.",
                    listOf(ToolParam("code", maxLength=60000))),
                ToolSpec("python_run", "Jalankan kode Python tertanam CPython di sandbox Hermes. WAJIB izin user; batas waktu/output, modul subprocess/socket diblokir.",
                    listOf(ToolParam("code", maxLength=60000),
                           ToolParam("max_seconds", ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=600.0)),
                    sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("python_isolated_run", "Jalankan Python di proses Android terpisah (:python), crash tidak membunuh Hermes. WAJIB izin user.",
                    listOf(ToolParam("code", maxLength=60000),
                           ToolParam("max_seconds", ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=600.0)),
                    sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("wasm_run", "Jalankan modul WebAssembly kecil (base64) di sandbox Chicory tanpa host import/jaringan/file. WAJIB izin user.",
                    listOf(ToolParam("module_base64", maxLength=200000),
                           ToolParam("function", required=false, maxLength=100),
                           ToolParam("args", required=false, maxLength=200)),
                    sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("memory_search_local", "Cari memori lokal SQLite FTS5 + vektor lokal (cosine hash-ngram), tanpa jaringan.",
                    listOf(ToolParam("query", maxLength=500))),
                ToolSpec("repo_install", "Download+ekstrak repo GitHub/GitLab/Bitbucket/Codeberg atau ZIP publik ke sandbox, inventaris+analisa. WAJIB izin user; install script asing tidak dijalankan.",
                    listOf(ToolParam("url", maxLength=2048),
                           ToolParam("ref", required=false, maxLength=200)),
                    sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("tool_install", "Pasang tool dari URL repo/ZIP publik ke sandbox Hermes. WAJIB izin user.",
                    listOf(ToolParam("url", maxLength=2048),
                           ToolParam("ref", required=false, maxLength=200)),
                    sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("tool_list", "Daftar repo/tool terpasang + tool dinamis terdaftar di sandbox Hermes."),
                ToolSpec("tool_remove", "Hapus repo/tool terpasang dari sandbox. WAJIB izin user.",
                    listOf(ToolParam("name", maxLength=100)),
                    sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("tool_propose", "Usulkan+daftarkan tool dinamis Python baru (manifest+ kode) setelah izin user. Bisa dipanggil berikutnya via dynamic_tool_run. Bukan self-modify APK.",
                    listOf(ToolParam("name", maxLength=64), ToolParam("description", maxLength=300),
                           ToolParam("code", maxLength=60000),
                           ToolParam("function", required=false, maxLength=100),
                           ToolParam("risk", required=false, maxLength=20)),
                    sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("dynamic_tool_run", "Jalankan tool dinamis Python terdaftar. WAJIB izin user.",
                    listOf(ToolParam("name", maxLength=64),
                           ToolParam("args_json", required=false, maxLength=8000)),
                    sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("browser_extract", "Ekstrak judul/teks/tautan/tabel halaman web publik (anti-SSRF). Hasil panjang dipaginasi: panggil lagi offset berikutnya, jangan anggap potongan sebagai utuh.",
                    listOf(ToolParam("url", maxLength=2048),
                        ToolParam("offset", type=ToolParamType.NUMBER, required=false, minValue=0.0, maxValue=500000.0))),
                ToolSpec("self_upgrade_plan", "Susun rencana upgrade diri Hermes (file/tool, risiko, tes) untuk persetujuan user. Belum eksekusi.",
                    listOf(ToolParam("title", maxLength=200), ToolParam("kind", maxLength=20, description="LOCAL_TOOL|CONFIG|NATIVE_APK"),
                           ToolParam("files", required=false, maxLength=1000), ToolParam("risks", required=false, maxLength=1000),
                           ToolParam("tests", required=false, maxLength=1000))),
                ToolSpec("self_upgrade_execute", "Eksekusi upgrade diri setelah izin user: snapshot, patch sandbox, tes Python, paket build, backend/CI bila terhubung. Tanpa silent install.",
                    listOf(ToolParam("title", maxLength=200), ToolParam("kind", maxLength=20),
                           ToolParam("files", required=false, maxLength=1000), ToolParam("risks", required=false, maxLength=1000),
                           ToolParam("tests", required=false, maxLength=1000), ToolParam("patch_code", required=false, maxLength=60000)),
                    sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("self_upgrade_status", "Status pipeline upgrade diri + snapshot/artifact."),
                ToolSpec("self_upgrade_rollback", "Pulihkan konfigurasi/tool/workflow dari snapshot sebelum upgrade. WAJIB izin user.",
                    sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("research_collect", "Riset Web terstruktur: ambil banyak URL publik (maks 10), ekstrak tabel perumahan/data, simpan proyek lokal. Baris belum terverifikasi ditandai, sumber wajib.",
                    listOf(ToolParam("project", maxLength=100), ToolParam("urls", maxLength=8000))),
                ToolSpec("research_export", "Ekspor tabel riset proyek ke CSV/Markdown.",
                    listOf(ToolParam("project", maxLength=100), ToolParam("format", required=false, maxLength=10))),
                ToolSpec("research_recheck", "Periksa ulang URL riset, bandingkan snapshot, sorot diff harga/stok/info.",
                    listOf(ToolParam("project", maxLength=100), ToolParam("url", maxLength=2048))),
                ToolSpec("a2a_card", "Kartu agen A2A Hermes (nama, versi, skill, batas sandbox code71) untuk penemuan antar-agen. Read-only."),
                ToolSpec("manus_task", "Kirim tugas ke Manus agent task API (api.manus.ai), poll sampai selesai, ambil jawaban. Bukan provider chat. WAJIB izin user; tiap tugas menghabiskan kredit Manus.",
                    listOf(ToolParam("prompt", maxLength=8000)),
                    sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("shell_run", "Shell advanced code84: pipeline terstruktur allowlist baca+tulis sandbox (mkdir/touch/cp/mv), sesi cwd/env, latar, riwayat. Operator ;&>< dilarang, hanya pipa. WAJIB izin user + pratinjau dampak.", listOf(ToolParam("command", maxLength=1000), ToolParam("background", required=false, description="true=proses latar+notifikasi"), ToolParam("preview", required=false, description="true=hanya pratinjau dampak")), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("js_run", "JavaScript inline Rhino sandbox, tanpa akses Java/Android/file/jaringan. WAJIB izin user.", listOf(ToolParam("code", maxLength=60000)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("sql_run", "SQL inline SQLite sandbox Hermes. WAJIB izin user.", listOf(ToolParam("sql", maxLength=20000)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("subagent_parallel", "Jalankan maks 8 subtugas Python paralel terisolasi sandbox, hasil digabung. WAJIB izin user.", listOf(ToolParam("tasks", maxLength=60000, description="Satu subtugas Python per blok dipisah ---")), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("a2a_fanout", "Fan-out A2A: pecah tugas ke maks 8 agen paralel sandbox, gabung bukti. WAJIB izin user.", listOf(ToolParam("tasks", maxLength=60000)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("checkpoint_save", "Simpan checkpoint durable filesDir agar survive reboot/update. WAJIB izin user.", listOf(ToolParam("state", maxLength=60000)), sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("checkpoint_resume", "Baca checkpoint durable terakhir Hermes."),
                ToolSpec("observability_status", "Status observability: audit, checkpoint, batas sandbox, tool terdaftar."),
                ToolSpec("browser_verify", "Verifikasi browser live: ekstrak halaman publik + status backend Playwright. WAJIB izin user.", listOf(ToolParam("url", maxLength=2048)), sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("subagent_full", "Subagent model penuh ala Zoro: maks 4 agen model terpisah konteks sendiri paralel (riset/coding/browser), lapor agen utama, rem biaya token, checkpoint. WAJIB izin user.", listOf(ToolParam("tasks", maxLength=60000, description="Satu tugas per blok dipisah ---, awali peran riset:/coding:/browser:")), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("relay_broadcast", "Broadcast relay code73 ke semua agent lokal terdaftar (riset/coding/browser), diproses model paralel, balasan masuk inbox hermes-main. Durable, anti-dobel. WAJIB izin user.", listOf(ToolParam("body", maxLength=20000), ToolParam("topic", required=false, maxLength=120)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("a2a_send", "Kirim pesan A2A relay code73 ke satu agent lokal (riset/coding/browser), diproses model, balasan masuk inbox. WAJIB izin user.", listOf(ToolParam("to", maxLength=64), ToolParam("body", maxLength=20000), ToolParam("topic", required=false, maxLength=120)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("a2a_inbox", "Baca inbox/outbox relay A2A code73 + daftar agent terdaftar dan status pesan. Read-only.", listOf(ToolParam("limit", type=ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=50.0))),
                ToolSpec("a2a_ack", "Tandai pesan relay A2A code73 sudah diterima/diproses (ack). WAJIB izin user.", listOf(ToolParam("id", maxLength=64)), sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("account_list", "Daftar profil multi-account Muse AI milik sendiri di Hermes + akun aktif + kuota manual + status key tersimpan (nilai key tidak pernah ditampilkan). Read-only."),
                ToolSpec("account_switch", "Pindah akun Muse AI aktif Hermes; konteks agent/inbox/tim ikut terisolasi per akun. WAJIB izin user.", listOf(ToolParam("id", maxLength=64)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("team_task", "Tugas tim agent code73. mode=commander|paralel|review|relay. Commander membagi baris tugas ke anggota, paralel broadcast bersamaan, review hasil agent pertama diteruskan reviewer, relay berantai hasil A jadi input B. WAJIB izin user.", listOf(ToolParam("mode", maxLength=20), ToolParam("task", maxLength=20000)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("account_add", "Tambah profil akun platform milik sendiri (Muse/Gemini/ChatGPT/dll) ke database multiagent code78. Login resmi oleh user, tanpa cookie-import/proxy. WAJIB izin user.", listOf(ToolParam("label", maxLength=80), ToolParam("platform", maxLength=60), ToolParam("email", required=false, maxLength=120)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("agent_list", "Daftar agent relay + akun platform + grup multiagent code78. Read-only."),
                ToolSpec("group_create", "Buat grup chat multiagent code78 dari member agent id (pisah koma), mode paralel|review|relay|commander. WAJIB izin user.", listOf(ToolParam("name", maxLength=80), ToolParam("members", maxLength=500), ToolParam("mode", required=false, maxLength=20)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("group_list", "Daftar grup chat multiagent + anggota + unread. Read-only."),
                ToolSpec("broadcast", "Broadcast 1-klik code78 ke anggota tim/grup terpilih via relay durable, proses paralel bila key ada, jujur QUEUED bila tidak. WAJIB izin user.", listOf(ToolParam("body", maxLength=20000), ToolParam("group_id", required=false, maxLength=64)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("quota_status", "Status kuota manual semua akun platform: persen, extra sisa, reset, peringatan mendekati habis. Read-only, tidak mengarang kuota."),
                ToolSpec("quota_update", "Update kuota manual satu akun platform code78 (persen terpakai, extra sisa, tanggal reset, kuota video, paket). WAJIB izin user.", listOf(ToolParam("id", maxLength=64), ToolParam("used_pct", type=ToolParamType.NUMBER, required=false, minValue=0.0, maxValue=100.0), ToolParam("extra_left", type=ToolParamType.NUMBER, required=false), ToolParam("reset_date", required=false, maxLength=40), ToolParam("video_quota", required=false, maxLength=60), ToolParam("plan", required=false, maxLength=60)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("notebook_list", "Daftar Global Notebook multiagent code78. Read-only."),
                ToolSpec("notebook_save", "Simpan/update catatan Markdown Global Notebook code78. WAJIB izin user.", listOf(ToolParam("title", maxLength=160), ToolParam("body", maxLength=60000), ToolParam("id", required=false, maxLength=64), ToolParam("tags", required=false, maxLength=200)), sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("notebook_delete", "Hapus catatan Global Notebook code78. WAJIB izin user.", listOf(ToolParam("id", maxLength=64)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("shortcut_list", "Daftar prompt shortcut code78 (ketik /trigger di chat). Read-only."),
                ToolSpec("shortcut_save", "Simpan prompt shortcut code78. WAJIB izin user.", listOf(ToolParam("trigger", maxLength=40), ToolParam("title", required=false, maxLength=120), ToolParam("body", maxLength=20000)), sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("shortcut_use", "Pakai prompt shortcut code78, kembalikan teks prompt hasil ekspansi. Read-only.", listOf(ToolParam("trigger", maxLength=40), ToolParam("rest", required=false, maxLength=8000))),
                ToolSpec("isolated_site_list", "Daftar custom isolated sites code78. Read-only."),
                ToolSpec("isolated_site_add", "Tambah situs AI terisolasi code78 (https resmi, login oleh user di WebView). WAJIB izin user.", listOf(ToolParam("label", maxLength=80), ToolParam("url", maxLength=500), ToolParam("account_label", required=false, maxLength=80)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("api_agent_list", "Daftar agen API/CLI OpenAI-compatible code78 (key di KeyVault, tidak ditampilkan). Read-only."),
                ToolSpec("api_agent_add", "Tambah agen API/CLI code78; key disimpan terpisah di KeyVault oleh user. WAJIB izin user.", listOf(ToolParam("name", maxLength=80), ToolParam("base_url", maxLength=500), ToolParam("model", maxLength=120)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("sync_status", "Status encrypted sync code78: endpoint, sync terakhir, jujur belum tersambung bila kosong. Read-only."),
                ToolSpec("activity_list", "Feed aktivitas Jaringan Hermes code78: share/broadcast/A2A/grup terbaru + unread. Read-only.", listOf(ToolParam("limit", type=ToolParamType.NUMBER, required=false, minValue=1.0, maxValue=50.0))),
                ToolSpec("share_file", "Bagikan file/space/goal/ide ke kontak/agen di Jaringan Hermes code78, tercatat di feed aktivitas. WAJIB izin user.", listOf(ToolParam("title", maxLength=200), ToolParam("path", maxLength=1000), ToolParam("to", required=false, maxLength=80), ToolParam("kind", required=false, maxLength=20)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("design_brief", "Design Lab code74: buat brief/PRD terstruktur dari instruksi, simpan artifact project aktif. Model bila key ada, kerangka deterministik berlabel jujur bila tidak. WAJIB izin user.", listOf(ToolParam("instruction", maxLength=20000)), sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("design_analyze", "Design Lab code74: analisis screenshot UI. image_path opsional di sandbox; model vision bila tersedia, selain itu checklist + metadata gambar nyata tanpa mengarang temuan. WAJIB izin user.", listOf(ToolParam("note", required=false, maxLength=4000), ToolParam("image_path", required=false, maxLength=500)), sensitive=true, risk=ToolRisk.WRITE),
                ToolSpec("penpot_task", "Design Lab code74: job Penpot MCP ke backend bengkel (antre durable bila offline, hasil ke inbox relay). Tidak jalan di HP. WAJIB izin user.", listOf(ToolParam("task", maxLength=20000)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("code_task", "Coding Lab code74: job OpenCode ke backend bengkel, satu komponen/file per tugas (antre durable bila offline, diff/laporan ke inbox). WAJIB izin user.", listOf(ToolParam("task", maxLength=20000)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("ui_test", "Test Lab code74: job Playwright desktop/mobile/aksesibilitas ke backend bengkel untuk URL/tugas (antre durable bila offline). WAJIB izin user.", listOf(ToolParam("task", required=false, maxLength=20000), ToolParam("url", required=false, maxLength=2048)), sensitive=true, risk=ToolRisk.SENSITIVE),
                ToolSpec("model_status", "Lab code74: status backend bengkel, model router per peran (Qwen/Coder/BGE-M3), antrean job. Read-only."),
                ToolSpec("project_status", "Lab code74: ringkasan project workspace aktif, job, artifact, backend, router. Read-only."),
                ToolSpec("browser_backend", "Playwright MCP resmi via backend bridge (tidak tertanam Android). action=extract|screenshot|goto. WAJIB izin user.",
                    listOf(ToolParam("action", maxLength=30), ToolParam("url", maxLength=2048)),
                    sensitive=true, risk=ToolRisk.WRITE)


            ))
        )

        /** Code89: end user tanpa upgrade diri/shell bebas/plugin/
         *  multi-account/Lab. Developer semua tool. */
        val DEVELOPER_ONLY = setOf(
            "self_upgrade_plan","self_upgrade_execute",
            "self_upgrade_status","self_upgrade_rollback",
            "shell_run","account_list","account_switch","account_add",
            "api_agent_add","isolated_site_add","design_brief",
            "design_analyze","penpot_task","code_task","ui_test")
        fun filterForEdition(
            specs: List<ToolSpec>,
            developer: Boolean =
                id.sukiapps.hermes.domain.Edition.isDeveloper
        ): List<ToolSpec> = if (developer) specs
            else specs.filter { it.name !in DEVELOPER_ONLY &&
                !it.name.startsWith("self_upgrade") }

        /**
         * Code89 analisa Nous: tool spec lazy per kategori — jangan
         * kirim 99 spec tiap request (hemat konteks Vivo). Inti selalu
         * ikut; kategori dipilih kata kunci prompt; cap 24 spec.
         */
        fun specsForPrompt(prompt: String,
                           developer: Boolean): List<ToolSpec> {
            val all = filterForEdition(hermesDefault().specs, developer)
            val p = prompt.lowercase()
            val core = setOf("hermes_self_status", "tool_list",
                "memory_search", "memory_write", "file_read",
                "observability_status", "web_search", "browser_extract",
                "python_run") + if (developer) setOf(
                "tool_install", "repo_install", "shell_run",
                "self_upgrade_plan", "self_upgrade_execute",
                "self_upgrade_status", "self_upgrade_rollback")
                else emptySet()
            val cats = listOf(
                listOf("python", "kode", "code", "script", "shell",
                    "terminal", "bug", "build", "gradle") to
                    listOf("python", "shell", "code", "file_", "git"),
                listOf("cari", "search", "web", "internet", "berita",
                    "harga", "terbaru") to
                    listOf("web", "search", "fetch", "browser"),
                listOf("akun", "account", "agent", "cron", "jadwal",
                    "jaringan") to
                    listOf("account", "agent", "cron", "schedule"),
                listOf("desain", "design", "ui", "gambar", "media",
                    "video") to
                    listOf("design", "media", "image", "penpot"),
                listOf("sql", "database", "data", "tabel") to
                    listOf("sql", "db_", "data"),
                listOf("upgrade", "soul", "jiwa", "plugin") to
                    listOf("self_upgrade", "soul", "plugin")
            )
            val wanted = cats.filter { (keys, _) ->
                keys.any { it in p } }.flatMap { it.second }
            val picked = all.filter { spec ->
                spec.name in core ||
                    wanted.any { spec.name.contains(it) } }
            // Inti tidak boleh terpotong cap: urutkan core dulu.
            val ordered = picked.sortedByDescending { it.name in core }
            return (if (ordered.size < 6)
                (all.filter { it.name in core } + all).distinctBy { it.name }
                else ordered).take(32)
        }
    }
}

/** Batas putaran tool dalam satu giliran chat — anti loop tak berujung. */
class ToolLoopGuard(
    val maxRounds: Int = DEFAULT_MAX_ROUNDS,
    val reason: String = "tugas standar"
) {
    private var rounds = 0
    val usedRounds: Int get() = rounds
    val remainingRounds: Int get() = (maxRounds - rounds).coerceAtLeast(0)
    val exhausted: Boolean get() = rounds >= maxRounds

    /** true bila putaran berikutnya masih boleh jalan. */
    fun tryAcquire(): Boolean {
        if (rounds >= maxRounds) return false
        rounds++
        return true
    }

    fun reset() { rounds = 0 }

    companion object {
        // v7.3: lama 4 untuk semua. Eksplorasi repo butuh
        // search -> info/readme -> tree/file beberapa kandidat,
        // jadi adaptif; sintesis final selalu di luar batas ini.
        const val DEFAULT_MAX_ROUNDS = 8
        const val REPO_EXPLORATION_MAX_ROUNDS = 12
        /** Batas keras anti-loop, berapa pun kompleksnya. */
        const val HARD_MAX_ROUNDS = 32

        /**
         * Cap adaptif (koreksi Surya): menyesuaikan pertanyaan,
         * konteks, antrean. Ringan cap kecil; berat/kompleks naik
         * bertahap dengan alasan terlihat di UI progres; sintesis
         * wajib setelah cap habis; batas keras HARD_MAX_ROUNDS.
         */
        fun planForPrompt(prompt: String,
                          queueDepth: Int = 0,
                          offline: Boolean = false): Pair<Int, String> {
            val p = prompt.lowercase()
            var score = 0; val why = mutableListOf<String>()
            if (prompt.length > 400) { score += 2; why += "prompt panjang" }
            if (prompt.length > 1500) { score += 2; why += "konteks besar" }
            val heavy = listOf("repo", "github", "analisa", "audit",
                "riset", "bandingkan", "semua", "lengkap", "mendalam",
                "arsitektur", "migrasi", "refactor", "debug")
            val hits = heavy.count { it in p }
            if (hits > 0) { score += hits * 2; why += "tugas berat" }
            val steps = listOf("lalu", "kemudian", "setelah itu",
                "dan juga", "sekalian").count { it in p }
            if (steps > 0) { score += steps; why += "multi-langkah" }
            if (queueDepth >= 3) { score -= 1; why += "antrean ramai" }
            val cap = when {
                score <= 0 -> 4
                score <= 2 -> 8
                score <= 5 -> 12
                score <= 9 -> 20
                else -> HARD_MAX_ROUNDS
            }.coerceAtMost(if (offline) 8 else HARD_MAX_ROUNDS)
                .coerceAtLeast(4)
            return cap to (why.distinct().joinToString(", ")
                .ifBlank { "tugas ringan" })
        }

        fun maxRoundsForPrompt(prompt: String): Int =
            planForPrompt(prompt).first

        fun forPrompt(prompt: String,
                      queueDepth: Int = 0): ToolLoopGuard {
            val (cap, reason) = planForPrompt(prompt, queueDepth)
            return ToolLoopGuard(cap, reason)
        }
    }
}

/** Bukti ringkas satu tool untuk sintesis/kelanjutan. */
data class ToolEvidence(
    val name: String,
    val ok: Boolean,
    val summary: String,
    val signature: String = ""
)

object ToolLoopPolicy {
    fun signature(name: String, argumentsJson: String): String =
        name + ":" + argumentsJson.trim().replace(Regex("\\s+"), "")

    /** Sintesis wajib saat batas habis, walau model masih minta tool. */
    fun shouldSynthesize(guard: ToolLoopGuard, modelWantsTools: Boolean): Boolean =
        guard.exhausted && modelWantsTools

    fun evidenceSufficient(evidence: List<ToolEvidence>): Boolean {
        val ok = evidence.filter { it.ok }
        val failures = evidence.count { !it.ok }
        return failures == 0 && ok.size >= 4 || ok.size >= 6
    }

    fun synthesisInstruction(
        evidence: List<ToolEvidence>,
        incomplete: Boolean
    ): String = buildString {
        appendLine("[PUTARAN SINTESIS FINAL — TANPA TOOL]")
        appendLine(
            "Batas eksplorasi tool giliran ini tercapai. Jangan panggil tool lagi. " +
                "Jawab SEKARANG hanya dari bukti terkumpul di bawah dan konteks percakapan. " +
                "Dilarang menjawab hanya bahwa batas tercapai."
        )
        if (incomplete) {
            appendLine(
                "Bukti belum cukup untuk kepastian penuh: sajikan temuan sementara, " +
                    "pisahkan yang sudah terverifikasi dari yang belum terverifikasi, " +
                    "dan sebut langkah eksplorasi berikutnya yang paling berguna."
            )
        }
        appendLine(
            "Untuk rekomendasi repo: bandingkan kandidat secukupnya, sebut URL sumber, " +
                "lisensi, bahasa/SDK, kecocokan Android/Kotlin, dan risiko. " +
                "Jangan klaim repo yang belum diperiksa sebagai rekomendasi final."
        )
        appendLine("Bukti tool:")
        if (evidence.isEmpty()) appendLine("- Belum ada hasil tool yang berhasil.")
        evidence.takeLast(16).forEach { e ->
            appendLine("- ${e.name} [${if (e.ok) "sukses" else "gagal"}]: ${e.summary.take(500)}")
        }
    }.trim()

    fun fallbackSynthesis(evidence: List<ToolEvidence>): String = buildString {
        appendLine("Eksplorasi mencapai batas giliran ini, jadi ini temuan sementaranya:")
        val ok = evidence.filter { it.ok }
        if (ok.isEmpty()) {
            appendLine("- Belum ada bukti tool yang berhasil dikumpulkan.")
        } else {
            ok.takeLast(8).forEach { appendLine("- ${it.name}: ${it.summary.take(300)}") }
        }
        val failed = evidence.filter { !it.ok }
        if (failed.isNotEmpty()) {
            appendLine("Yang belum terverifikasi:")
            failed.takeLast(4).forEach { appendLine("- ${it.name}: ${it.summary.take(220)}") }
        }
        append("Gunakan tombol Lanjutkan eksplorasi untuk meneruskan tanpa mengulang tool yang sudah berhasil.")
    }.trim()

    fun continuationPrompt(
        originalPrompt: String,
        evidence: List<ToolEvidence>
    ): String = buildString {
        appendLine("Lanjutkan eksplorasi untuk pertanyaan awal berikut:")
        appendLine(originalPrompt)
        appendLine()
        appendLine("Tool yang SUDAH berhasil — jangan ulangi panggilan yang sama:")
        val ok = evidence.filter { it.ok }
        if (ok.isEmpty()) appendLine("- (belum ada)")
        ok.forEach { appendLine("- ${it.name}: ${it.summary.take(350)}") }
        val failed = evidence.filter { !it.ok }
        if (failed.isNotEmpty()) {
            appendLine("Tool yang gagal — hanya coba lagi bila strategi/argumen berubah:")
            failed.forEach { appendLine("- ${it.name}: ${it.summary.take(220)}") }
        }
        appendLine()
        append(
            "Lanjutkan dari bukti itu: prioritaskan repo_search -> repo_info/readme -> " +
                "tree/file seperlunya, bandingkan kandidat, sebut URL sumber, lisensi, " +
                "bahasa/SDK, kecocokan Android/Kotlin, dan risiko. Berhenti eksplorasi " +
                "begitu bukti cukup, lalu sintesis."
        )
    }.trim()
}

/**
 * Ringkas hasil tool besar sebelum masuk konteks: kepala + baris kunci
 * (URL/lisensi/bahasa/Android/Kotlin) + ekor, bukan potong buta.
 */
fun summarizeToolResult(text: String, maxChars: Int = 5_000): String {
    if (text.length <= maxChars) return text
    val marker = "\n…[hasil tool ${text.length} karakter diringkas ke $maxChars; " +
        "untuk utuh panggil lagi dengan offset/pagination bila tool mendukung]"
    val budget = (maxChars - marker.length).coerceAtLeast(200)
    val head = text.take(budget * 45 / 100)
    val tail = text.takeLast(budget * 15 / 100)
    val keyWords = listOf(
        "http://", "https://", "license", "lisensi", "android", "kotlin",
        "java", "sdk", "stars", "updated", "language", "bahasa"
    )
    val keyLines = text.lineSequence()
        .filter { line -> keyWords.any { it in line.lowercase() } }
        .distinct()
        .joinToString("\n")
        .take(budget * 35 / 100)
    return buildString {
        append(head)
        if (keyLines.isNotBlank()) append("\n…[baris kunci]\n").append(keyLines)
        append("\n…[ekor hasil]\n").append(tail)
        append(marker)
    }
}

/** Batasi hasil tool sebelum masuk konteks; penanda eksplisit bila dipotong. */
fun capToolResult(text: String, maxChars: Int = 8_000): String =
    summarizeToolResult(text, maxChars)
