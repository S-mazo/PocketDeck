use pocketdeck_agent::protocol::SonarChannel;

#[test]
fn mini_sonar_accepts_only_known_channel_selectors() {
    for (id, channel) in [
        ("gaming", SonarChannel::Gaming),
        ("media", SonarChannel::Media),
        ("aux", SonarChannel::Aux),
        ("chat", SonarChannel::Chat),
    ] {
        assert_eq!(SonarChannel::parse(id), Some(channel.clone()));
        assert_eq!(serde_json::to_string(&channel).unwrap(), format!("\"{id}\""));
    }
    for invalid in ["master", "stream", "mic", "GAMING", "{0.0.0.00000000}.{id}", ""] {
        assert_eq!(SonarChannel::parse(invalid), None);
    }
}

#[cfg(windows)]
#[test]
#[ignore = "requires this Windows PC to have SteelSeries GG and all four virtual outputs active"]
fn mini_sonar_reads_all_four_channels_without_changing_audio() {
    let audio = pocketdeck_agent::windows_audio::read_audio_snapshot();
    assert!(audio.core_audio_ok);
    for channel in [SonarChannel::Gaming, SonarChannel::Media, SonarChannel::Aux, SonarChannel::Chat] {
        let matches: Vec<_> = audio.sonar_channels.iter().filter(|s| s.channel == channel).collect();
        assert_eq!(matches.len(), 1, "Windows did not report exactly one active {channel:?} endpoint");
        assert!(matches[0].volume_percent <= 100);
        println!("{channel:?}: {}%, muted={}", matches[0].volume_percent, matches[0].muted);
    }
}

