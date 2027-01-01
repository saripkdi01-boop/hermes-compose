// Server relay Hermes siap deploy (code83): std-only HTTP.
// Jalankan: cargo run --release --bin hermes-relay-server -- 8787
// Endpoint: GET /health, POST /messages, GET /messages?to=<agen>
// Server eksternal BELUM hidup sampai Kapten mendeploy-nya.
use std::io::{Read, Write};
use std::net::TcpListener;
use std::sync::{Arc, Mutex};
fn main() {
    let port: u16 = std::env::args()
        .nth(1)
        .and_then(|s| s.parse().ok())
        .unwrap_or(8787);
    let listener = TcpListener::bind(("0.0.0.0", port)).expect("bind");
    let store: Arc<Mutex<Vec<String>>> = Arc::new(Mutex::new(Vec::new()));
    println!("hermes-relay-server siap di :{port}");
    for stream in listener.incoming() {
        let Ok(mut s) = stream else { continue };
        let store = Arc::clone(&store);
        std::thread::spawn(move || {
            let mut buf = [0u8; 16384];
            let n = s.read(&mut buf).unwrap_or(0);
            let req = String::from_utf8_lossy(&buf[..n]).to_string();
            let body = req.split("\r\n\r\n").nth(1).unwrap_or("").to_string();
            let resp = if req.starts_with("GET /health") {
                "{\"ok\":true,\"service\":\"hermes-relay\"}".to_string()
            } else if req.starts_with("POST /messages") {
                store.lock().unwrap().push(body);
                "{\"ok\":true,\"status\":\"ACKED\"}".to_string()
            } else if req.starts_with("GET /messages") {
                format!(
                    "{{\"ok\":true,\"messages\":[{}]}}",
                    store.lock().unwrap().join(",")
                )
            } else {
                "{\"ok\":false}".to_string()
            };
            let _ = s.write_all(format!("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\n\r\n{}", resp.len(), resp).as_bytes());
        });
    }
}
