package dev.skysurveyor.sound;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.fabricmc.fabric.api.client.sound.v1.FabricSoundInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;

import dev.skysurveyor.settings.SoundSettings;
import dev.skysurveyor.util.DataFolder;

// client thread. surveyors own alert sounds on this client only, ui slider. no game sound is replaced, muted or listened for
public final class LiveSounds {
	// sounds.json, stream of fabrics empty sound, getAudioStream feeds the file
	private static final Identifier FILE_SOUND = Identifier.fromNamespaceAndPath("skysurveyor", "alert_file");

	private final Supplier<SoundSettings> settings;
	// file name, why. event log + checks
	private final BiConsumer<String, String> broken;
	private SoundInstance playing;
	private volatile String lastBroken;

	public LiveSounds(Supplier<SoundSettings> settings, BiConsumer<String, String> broken) {
		this.settings = settings;
		this.broken = broken;
	}

	public static Path folder(Minecraft client) {
		return DataFolder.in(client.gameDirectory.toPath()).resolve(SoundFiles.FOLDER);
	}

	public void play(Minecraft client, AlertSound alert) {
		SoundSettings saved = settings.get();
		play(client, alert, saved.pick(alert), saved.volume(alert));
	}

	// also the settings page, to hear a pick
	public void play(Minecraft client, AlertSound alert, String saved, int volume) {
		SoundPick pick = SoundPick.parse(saved);
		if (pick == null) pick = new SoundPick.BuiltIn(alert.fallback());
		float v = volume / 100f;
		if (pick instanceof SoundPick.Silent || v <= 0) return;
		SoundInstance sound = switch (pick) {
			case SoundPick.BuiltIn b -> builtIn(b.sound(), v);
			case SoundPick.OwnFile f -> new FileSound(folder(client), f.name(), v, why -> client.execute(() -> {
				fail(f.name(), why);
				start(client, builtIn(alert.fallback(), v));
			}));
			case SoundPick.Silent s -> null;
		};
		start(client, sound);
	}

	// null = every file played
	public String lastBroken() {
		return lastBroken;
	}

	private void start(Minecraft client, SoundInstance sound) {
		// a long file cant pile up
		if (playing != null) client.getSoundManager().stop(playing);
		playing = sound;
		client.getSoundManager().play(sound);
	}

	private void fail(String name, String why) {
		lastBroken = name;
		broken.accept(name, why);
	}

	private static SoundInstance builtIn(BuiltInSound sound, float volume) {
		return SimpleSoundInstance.forUI(event(sound), sound.pitch(), volume);
	}

	private static SoundEvent event(BuiltInSound sound) {
		return switch (sound) {
			case PLING -> SoundEvents.NOTE_BLOCK_PLING.value();
			case BASS -> SoundEvents.NOTE_BLOCK_BASS.value();
			case BELL -> SoundEvents.NOTE_BLOCK_BELL.value();
			case CHIME -> SoundEvents.NOTE_BLOCK_CHIME.value();
			case HARP -> SoundEvents.NOTE_BLOCK_HARP.value();
			case BIT -> SoundEvents.NOTE_BLOCK_BIT.value();
			case XYLOPHONE -> SoundEvents.NOTE_BLOCK_XYLOPHONE.value();
			case COW_BELL -> SoundEvents.NOTE_BLOCK_COW_BELL.value();
			case DING -> SoundEvents.ARROW_HIT_PLAYER;
			case XP -> SoundEvents.EXPERIENCE_ORB_PICKUP;
			case LEVEL_UP -> SoundEvents.PLAYER_LEVELUP;
			case ANVIL -> SoundEvents.ANVIL_LAND;
			case AMETHYST -> SoundEvents.AMETHYST_BLOCK_CHIME;
			case BEACON -> SoundEvents.BEACON_ACTIVATE;
		};
	}

	// ui sound like forUI: no position, no falloff
	private static final class FileSound extends AbstractSoundInstance implements FabricSoundInstance {
		private final Path folder;
		private final String name;
		private final Consumer<String> failed;

		FileSound(Path folder, String name, float volume, Consumer<String> failed) {
			super(FILE_SOUND, SoundSource.UI, SoundInstance.createUnseededRandom());
			this.folder = folder;
			this.name = name;
			this.failed = failed;
			this.volume = volume;
			this.pitch = 1;
			this.relative = true;
			this.attenuation = SoundInstance.Attenuation.NONE;
		}

		@Override
		public CompletableFuture<AudioStream> getAudioStream(SoundBufferLibrary library, Identifier id, boolean repeatInstantly) {
			// file checks here, off the client thread
			return CompletableFuture.supplyAsync(() -> {
				Path file = SoundFiles.resolve(folder, name);
				if (file == null) {
					failed.accept("missing, a folder, a link or over 5 MB");
					throw new CompletionException(new IOException(name + " not playable"));
				}
				InputStream in = null;
				try {
					in = new BufferedInputStream(Files.newInputStream(file));
					return new JOrbisAudioStream(in);
				} catch (IOException | RuntimeException e) {
					// opus in an .ogg wrapper lands here too
					closeQuietly(in);
					failed.accept("not Ogg Vorbis or unreadable (" + e.getMessage() + ")");
					throw new CompletionException(e);
				}
			}, Util.nonCriticalIoPool());
		}

		private static void closeQuietly(InputStream in) {
			if (in == null) return;
			try {
				in.close();
			} catch (IOException ignored) {
				// nothing left to do
			}
		}
	}
}
