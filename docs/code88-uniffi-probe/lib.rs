uniffi::setup_scaffolding!();
#[uniffi::export]
pub fn classify_code(text: String) -> i32 {
    let t = text.to_lowercase();
    if t.contains("berhenti") { 4 } else if t.contains("koreksi") { 2 } else { 0 }
}
