// Read-only smoke test against whatever media is already open. No playback changes.
#[cfg(windows)]
#[test]
#[ignore = "requires an active media player that publishes Windows timeline properties"]
fn local_player_reports_timeline() {
    let sessions = pocketdeck_agent::windows_media::read_media_snapshot(None, 0).sessions;
    let timelines: Vec<_> = sessions.iter().filter_map(|m| m.timeline.as_ref()).collect();
    println!("Windows media sessions: {}, timelines: {}", sessions.len(), timelines.len());
    for line in &timelines {
        assert!((0..=line.duration_ms).contains(&line.position_ms));
        println!("Timeline sampled: position {} ms / {} ms, seek {}", line.position_ms, line.duration_ms, line.can_seek);
    }
    assert!(!timelines.is_empty(), "No active player reported its timeline");
}
