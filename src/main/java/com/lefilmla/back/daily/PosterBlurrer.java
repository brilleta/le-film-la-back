package com.lefilmla.back.daily;

import com.lefilmla.back.config.CacheConfig;
import com.lefilmla.back.exception.UpstreamException;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Affiche en indice : téléchargée par le back puis réduite à quelques pixels (moyenne par zone) et servie en PNG.
 * Le front l'agrandit avec un flou CSS ; l'affiche nette et son URL ne lui parviennent jamais.
 */
@Component
public class PosterBlurrer {

	private final RestClient imageClient;

	private final HintProperties properties;

	public PosterBlurrer(RestClient.Builder builder, HintProperties properties) {
		// Client sans le jeton TMDB : les images sont publiques
		this.imageClient = builder.build();
		this.properties = properties;
	}

	/** PNG de {@code width} pixels de large ; mis en cache (une affiche par jour et par niveau). */
	@Cacheable(cacheNames = CacheConfig.DAILY_POSTERS, key = "#posterPath + ':' + #width")
	public byte[] blurred(String posterPath, int width) {
		byte[] original;
		try {
			original = imageClient.get().uri(properties.posterSource() + posterPath).retrieve().body(byte[].class);
		}
		catch (RestClientException ex) {
			throw new UpstreamException("Affiche TMDB injoignable", ex);
		}
		return shrink(original, width);
	}

	static byte[] shrink(byte[] image, int width) {
		try {
			BufferedImage source = ImageIO.read(new ByteArrayInputStream(image));
			if (source == null) {
				throw new UpstreamException("Affiche TMDB illisible", null);
			}
			int height = Math.max(1, Math.round((float) source.getHeight() * width / source.getWidth()));
			// SCALE_AREA_AVERAGING : chaque pixel est la moyenne de sa zone, pas un pixel choisi (qui resterait net)
			Image scaled = source.getScaledInstance(width, height, Image.SCALE_AREA_AVERAGING);
			BufferedImage tiny = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
			Graphics2D graphics = tiny.createGraphics();
			graphics.drawImage(scaled, 0, 0, null);
			graphics.dispose();
			ByteArrayOutputStream png = new ByteArrayOutputStream();
			ImageIO.write(tiny, "png", png);
			return png.toByteArray();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}
}
