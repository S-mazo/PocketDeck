pub mod auth;
pub mod config;
mod deck_gif;
pub mod deck_pads;
pub mod protocol;
pub mod phone_deck;
pub mod server;
pub mod sonar_routing;
pub mod tray;
pub mod studio_schedule;
pub mod windows_audio;
pub mod windows_media;
pub mod windows_system;

#[cfg(windows)]
pub mod desktop;
