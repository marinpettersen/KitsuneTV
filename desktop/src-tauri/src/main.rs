// Jangan tampilkan jendela konsol di build release Windows.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

//! KitsuneTV desktop: Tauri membungkus frontend web.
//!
//! Alur: jendela terbuka di halaman pembuka lokal (`../splash`), aplikasi menjalankan backend
//! Python hasil PyInstaller (resource `backend/`) di 127.0.0.1, lalu halaman pembuka memindah
//! jendela ke URL backend setelah `/api/ping` menjawab. Frontend dilayani langsung oleh backend,
//! jadi tidak ada perubahan di sisi web.

use std::fs::{self, File};
use std::io::{Read, Write};
use std::net::{SocketAddr, TcpListener, TcpStream};
use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};
use std::sync::{Arc, Mutex};
use std::thread;
use std::time::{Duration, Instant};

use serde::Serialize;
use tauri::{Manager, RunEvent};

/// Port tetap supaya localStorage WebView (tema, dll.) tetap sama antar peluncuran.
const PREFERRED_PORT: u16 = 8767;
const READY_TIMEOUT: Duration = Duration::from_secs(90);

#[derive(Clone, Serialize)]
struct Status {
    state: &'static str, // "starting" | "ready" | "error"
    url: String,
    message: String,
}

struct AppState {
    status: Arc<Mutex<Status>>,
    child: Arc<Mutex<Option<Child>>>,
    port: Mutex<u16>,
}

fn set_status(status: &Arc<Mutex<Status>>, state: &'static str, url: String, message: String) {
    if let Ok(mut s) = status.lock() {
        *s = Status { state, url, message };
    }
}

#[tauri::command]
fn backend_status(state: tauri::State<'_, AppState>) -> Status {
    state.status.lock().map(|s| s.clone()).unwrap_or(Status {
        state: "error",
        url: String::new(),
        message: "Status backend tidak terbaca".into(),
    })
}

fn pick_port() -> u16 {
    if TcpListener::bind(("127.0.0.1", PREFERRED_PORT)).is_ok() {
        return PREFERRED_PORT;
    }
    TcpListener::bind(("127.0.0.1", 0))
        .and_then(|l| l.local_addr())
        .map(|a| a.port())
        .unwrap_or(PREFERRED_PORT)
}

/// Permintaan HTTP minimal tanpa dependensi tambahan. Mengembalikan true bila status 200.
fn http_request(port: u16, method: &str, path: &str) -> bool {
    let addr = SocketAddr::from(([127, 0, 0, 1], port));
    let Ok(mut s) = TcpStream::connect_timeout(&addr, Duration::from_millis(500)) else {
        return false;
    };
    let _ = s.set_read_timeout(Some(Duration::from_millis(800)));
    let _ = s.set_write_timeout(Some(Duration::from_millis(800)));
    let req = format!(
        "{method} {path} HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
    );
    if s.write_all(req.as_bytes()).is_err() {
        return false;
    }
    let mut buf = [0u8; 16];
    let n = s.read(&mut buf).unwrap_or(0);
    buf[..n].starts_with(b"HTTP/1.1 200")
}

fn tail_lines(path: &Path, n: usize) -> String {
    let text = fs::read_to_string(path).unwrap_or_default();
    let lines: Vec<&str> = text.lines().collect();
    lines[lines.len().saturating_sub(n)..].join("\n")
}

fn backend_exe(dir: &Path) -> PathBuf {
    if cfg!(windows) {
        dir.join("kitsune-backend.exe")
    } else {
        dir.join("kitsune-backend")
    }
}

fn spawn_backend(backend_dir: &Path, data_dir: &Path, port: u16, log: &Path) -> Result<Child, String> {
    let exe = backend_exe(backend_dir);
    if !exe.is_file() {
        return Err(format!("File backend tidak ditemukan: {}", exe.display()));
    }
    let out = File::create(log).map_err(|e| format!("Tidak bisa membuat log {}: {e}", log.display()))?;
    let err = out.try_clone().map_err(|e| e.to_string())?;
    let mut cmd = Command::new(&exe);
    cmd.current_dir(backend_dir)
        .env("APP_HOST", "127.0.0.1")
        .env("APP_PORT", port.to_string())
        .env("PYTHONUTF8", "1");
    // Nama variabel baru (KITSUNETV_*, v4) dan lama (TATAP_*) diisi dua-duanya, supaya
    // backend sebelum dan sesudah rename sama-sama menemukan lokasi data dan frontend.
    for prefix in ["KITSUNETV", "TATAP"] {
        cmd.env(format!("{prefix}_DATABASE_PATH"), data_dir.join("anime.db"))
            .env(format!("{prefix}_CACHE_DIR"), data_dir.join("cache"))
            .env(format!("{prefix}_FRONTEND_DIR"), backend_dir.join("frontend"));
    }
    cmd.stdin(Stdio::null())
        .stdout(Stdio::from(out))
        .stderr(Stdio::from(err));
    #[cfg(windows)]
    {
        use std::os::windows::process::CommandExt;
        cmd.creation_flags(0x0800_0000); // CREATE_NO_WINDOW
    }
    cmd.spawn().map_err(|e| format!("Gagal menjalankan {}: {e}", exe.display()))
}

fn stop_backend(state: &AppState) {
    let port = state.port.lock().map(|p| *p).unwrap_or(PREFERRED_PORT);
    let child = state.child.lock().ok().and_then(|mut c| c.take());
    if let Some(mut child) = child {
        // Minta backend berhenti dengan rapi (tutup SQLite), lalu paksa bila masih hidup.
        http_request(port, "POST", "/api/shutdown");
        let deadline = Instant::now() + Duration::from_millis(1500);
        while Instant::now() < deadline {
            if matches!(child.try_wait(), Ok(Some(_))) {
                return;
            }
            thread::sleep(Duration::from_millis(50));
        }
        let _ = child.kill();
        let _ = child.wait();
    }
}

fn main() {
    let app = tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![backend_status])
        .setup(|app| {
            let status = Arc::new(Mutex::new(Status {
                state: "starting",
                url: String::new(),
                message: String::new(),
            }));
            let child: Arc<Mutex<Option<Child>>> = Arc::new(Mutex::new(None));
            let port = pick_port();
            app.manage(AppState {
                status: status.clone(),
                child: child.clone(),
                port: Mutex::new(port),
            });

            let resource_dir = app.path().resource_dir().map_err(|e| e.to_string())?;
            let data_dir = app.path().app_data_dir().map_err(|e| e.to_string())?;
            let _ = fs::create_dir_all(&data_dir);
            let backend_dir = resource_dir.join("backend");
            let log = data_dir.join("backend.log");

            match spawn_backend(&backend_dir, &data_dir, port, &log) {
                Err(msg) => set_status(&status, "error", String::new(), msg),
                Ok(c) => {
                    if let Ok(mut slot) = child.lock() {
                        *slot = Some(c);
                    }
                    // Pantau kesiapan di thread terpisah supaya jendela langsung muncul.
                    thread::spawn(move || {
                        let started = Instant::now();
                        loop {
                            if http_request(port, "GET", "/api/ping") {
                                set_status(&status, "ready", format!("http://127.0.0.1:{port}/"), String::new());
                                return;
                            }
                            let exited = child
                                .lock()
                                .ok()
                                .and_then(|mut c| c.as_mut().and_then(|c| c.try_wait().ok().flatten()));
                            if exited.is_some() || started.elapsed() > READY_TIMEOUT {
                                let why = if exited.is_some() {
                                    "Backend berhenti saat dinyalakan."
                                } else {
                                    "Backend tidak menjawab dalam 90 detik."
                                };
                                let msg = format!(
                                    "{why}\nLog: {}\n\n{}",
                                    log.display(),
                                    tail_lines(&log, 8)
                                );
                                set_status(&status, "error", String::new(), msg);
                                return;
                            }
                            thread::sleep(Duration::from_millis(250));
                        }
                    });
                }
            }
            Ok(())
        })
        .build(tauri::generate_context!())
        .expect("gagal membangun aplikasi KitsuneTV");

    app.run(|handle, event| {
        if let RunEvent::Exit = event {
            if let Some(state) = handle.try_state::<AppState>() {
                stop_backend(&state);
            }
        }
    });
}
