use pocketdeck_agent::auth::{is_private_ipv4, AuthStore};
use pocketdeck_agent::config::AgentConfig;
use pocketdeck_agent::protocol::{CommandRequest, WsEnvelope};
use std::net::Ipv4Addr;

#[test]
fn one_time_pairing_code_succeeds_once_and_rejects_replay() {
    let tmp = std::env::temp_dir().join(format!("pd_test_{}.json", uuid::Uuid::new_v4()));
    let store = AuthStore::load_or_create(tmp.clone()).unwrap();

    let pending = store.generate_one_time_pairing_code(120);
    let (device_id, token) = store
        .redeem_pairing_code(&pending.code, "Pixel 8 Pro")
        .expect("First redemption should succeed");

    // Token must authenticate
    assert_eq!(
        store.verify_bearer_token(&token).as_deref(),
        Some(device_id.as_str())
    );

    // Replay of same QR code MUST fail
    let replay = store.redeem_pairing_code(&pending.code, "Attacker Phone");
    assert!(replay.is_err(), "One-time QR code must not be reusable");

    let _ = std::fs::remove_file(tmp);
}

#[test]
fn unpaired_and_revoked_devices_are_rejected() {
    let tmp = std::env::temp_dir().join(format!("pd_revoke_{}.json", uuid::Uuid::new_v4()));
    let store = AuthStore::load_or_create(tmp.clone()).unwrap();

    // Unpaired random bearer token must be rejected
    assert!(store
        .verify_bearer_token("deadbeefdeadbeefdeadbeefdeadbeef")
        .is_none());

    // Pair then revoke
    let pending = store.generate_one_time_pairing_code(120);
    let (device_id, token) = store
        .redeem_pairing_code(&pending.code, "Galaxy S24")
        .unwrap();
    assert!(store.verify_bearer_token(&token).is_some());

    assert!(store.revoke_device(&device_id).unwrap());
    assert!(
        store.verify_bearer_token(&token).is_none(),
        "Revoked phone must immediately lose access"
    );

    let _ = std::fs::remove_file(tmp);
}

#[test]
fn private_lan_ip_filter_allows_rfc1918_and_blocks_public() {
    assert!(is_private_ipv4(Ipv4Addr::new(192, 168, 1, 42), false));
    assert!(is_private_ipv4(Ipv4Addr::new(10, 0, 0, 15), false));
    assert!(is_private_ipv4(Ipv4Addr::new(172, 16, 4, 10), false));

    // Public IPs and metadata link-local must be rejected
    assert!(!is_private_ipv4(Ipv4Addr::new(8, 8, 8, 8), false));
    assert!(!is_private_ipv4(Ipv4Addr::new(1, 1, 1, 1), false));
    assert!(!is_private_ipv4(Ipv4Addr::new(169, 254, 169, 254), false));
}

#[test]
fn allowlisted_apps_reject_arbitrary_shell_commands() {
    let cfg = AgentConfig::default();
    assert!(cfg.find_allowlisted_app("spotify").is_some());
    assert!(cfg.find_allowlisted_app("cmd.exe /c calc").is_none());
    assert!(cfg.find_allowlisted_app("../powershell.exe").is_none());
}

#[test]
fn protocol_json_matches_android_contract() {
    let cmd = CommandRequest {
        request_id: "req-1".into(),
        action: "audio_switch_output".into(),
        session_id: None,
        volume_percent: None,
        muted: None,
        output_id: Some("out_headphones_usb".into()),
        process_id: None,
        app_id: None,
        phone_deck: None,
        phone_edit_ack: None,
        position_ms: None,
    };
    let json = serde_json::to_string(&cmd).unwrap();
    assert!(json.contains("\"request_id\":\"req-1\""));
    assert!(json.contains("\"output_id\":\"out_headphones_usb\""));

    let env = WsEnvelope::error("Salida desconectada");
    let env_json = serde_json::to_string(&env).unwrap();
    assert!(env_json.contains("\"type\":\"error\""));
}

#[test]
fn desktop_qr_keeps_the_android_pairing_contract() {
    let text = pocketdeck_agent::windows_system::pairing_uri(
        "192.168.1.60",
        8443,
        "TEST",
        "FP",
        "PC & café",
    )
    .unwrap();
    let uri = url::Url::parse(&text).unwrap();
    assert_eq!(uri.scheme(), "pocketdeck");
    assert_eq!(uri.host_str(), Some("pair"));
    assert!(uri
        .query_pairs()
        .any(|(key, val)| key == "pc" && val == "PC & café"));
}

#[test]
fn start_menu_launcher_accepts_ids_not_commands_or_paths() {
    use pocketdeck_agent::windows_system::valid_start_app_id;
    assert!(valid_start_app_id(
        "Microsoft.WindowsCalculator_8wekyb3d8bbwe!App"
    ));
    for value in [
        "",
        "../cmd.exe",
        r"C:\test.exe",
        "test&notepad",
        "https://example.com",
    ] {
        assert!(!valid_start_app_id(value));
    }
}
