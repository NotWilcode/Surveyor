package dev.skysurveyor.util;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

// one public text file, sends nothing about u
public final class RemoteText {
	private RemoteText() {
	}

	// max in bytes
	public static String get(URI uri, String version, int max) throws IOException, InterruptedException {
		try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build()) {
			HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).header("User-Agent", "Surveyor/" + version).GET().build();
			HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
			// never more than the cap in memory
			try (InputStream in = response.body()) {
				if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
				byte[] bytes = in.readNBytes(max + 1);
				if (bytes.length > max) throw new IOException("too big");
				return new String(bytes, StandardCharsets.UTF_8);
			}
		}
	}
}
