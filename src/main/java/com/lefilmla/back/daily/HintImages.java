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
 * Images des indices : téléchargées par le back, puis réduites (moyenne par zone) ou recadrées, et servies en PNG.
 * Le front n'en connaît jamais l'URL TMDB.
 */
@Component
public class HintImages {

	/** Part de l'image gardée par {@link #cropped} : un détail, pas la scène entière. */
	static final double CROP_WIDTH = 0.4;

	static final double CROP_HEIGHT = 0.55;

	private final RestClient imageClient;

	public HintImages(RestClient.Builder builder) {
		// Client sans le jeton TMDB : les images sont publiques
		this.imageClient = builder.build();
	}

	/** PNG de {@code width} pixels de large ; mis en cache (une image par jour et par niveau). */
	@Cacheable(cacheNames = CacheConfig.DAILY_POSTERS, key = "#url + ':' + #width")
	public byte[] shrunk(String url, int width) {
		return shrink(download(url), width);
	}

	/** PNG du centre de l'image ({@link #CROP_WIDTH} × {@link #CROP_HEIGHT}) ; mis en cache. */
	@Cacheable(cacheNames = CacheConfig.DAILY_POSTERS, key = "#url + ':crop'")
	public byte[] cropped(String url) {
		return crop(download(url));
	}

	private byte[] download(String url) {
		try {
			return imageClient.get().uri(url).retrieve().body(byte[].class);
		}
		catch (RestClientException ex) {
			throw new UpstreamException("Image TMDB injoignable", ex);
		}
	}

	static byte[] shrink(byte[] image, int width) {
		BufferedImage source = read(image);
		int height = Math.max(1, Math.round((float) source.getHeight() * width / source.getWidth()));
		// SCALE_AREA_AVERAGING : chaque pixel est la moyenne de sa zone, pas un pixel choisi (qui resterait net)
		Image scaled = source.getScaledInstance(width, height, Image.SCALE_AREA_AVERAGING);
		BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = result.createGraphics();
		graphics.drawImage(scaled, 0, 0, null);
		graphics.dispose();
		return png(result);
	}

	static byte[] crop(byte[] image) {
		BufferedImage source = read(image);
		int width = Math.max(1, (int) Math.round(source.getWidth() * CROP_WIDTH));
		int height = Math.max(1, (int) Math.round(source.getHeight() * CROP_HEIGHT));
		BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = result.createGraphics();
		int x = (source.getWidth() - width) / 2;
		int y = (source.getHeight() - height) / 2;
		graphics.drawImage(source.getSubimage(x, y, width, height), 0, 0, null);
		graphics.dispose();
		return png(result);
	}

	private static BufferedImage read(byte[] image) {
		try {
			BufferedImage source = ImageIO.read(new ByteArrayInputStream(image));
			if (source == null) {
				throw new UpstreamException("Image TMDB illisible", null);
			}
			return source;
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static byte[] png(BufferedImage image) {
		try {
			ByteArrayOutputStream png = new ByteArrayOutputStream();
			ImageIO.write(image, "png", png);
			return png.toByteArray();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}
}
