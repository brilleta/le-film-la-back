package com.lefilmla.back.daily;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.match.MockRestRequestMatchers;
import org.springframework.web.client.RestClient;

class HintImagesTest {

	/** Affiche 92×138 : moitié haute blanche, moitié basse noire, avec un détail rouge d'un pixel. */
	private static byte[] poster(String format) throws IOException {
		BufferedImage image = new BufferedImage(92, 138, BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = image.createGraphics();
		graphics.setColor(Color.WHITE);
		graphics.fillRect(0, 0, 92, 69);
		graphics.setColor(Color.BLACK);
		graphics.fillRect(0, 69, 92, 69);
		graphics.dispose();
		image.setRGB(10, 10, Color.RED.getRGB());
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		ImageIO.write(image, format, bytes);
		return bytes.toByteArray();
	}

	@Test
	void jpegPosterIsShrunkToATinyPngKeepingItsShape() throws IOException {
		BufferedImage tiny = ImageIO.read(new ByteArrayInputStream(HintImages.shrink(poster("jpg"), 6)));

		assertThat(tiny.getWidth()).isEqualTo(6);
		assertThat(tiny.getHeight()).isEqualTo(9);
		// les couleurs sont moyennées : le haut reste clair, le bas sombre, le détail rouge disparaît
		assertThat(new Color(tiny.getRGB(3, 0)).getGreen()).isGreaterThan(200);
		assertThat(new Color(tiny.getRGB(3, 8)).getGreen()).isLessThan(50);
		Color corner = new Color(tiny.getRGB(0, 0));
		assertThat(corner.getRed() - corner.getGreen()).isLessThan(30);
	}

	@Test
	void sharperLevelIsWider() throws IOException {
		BufferedImage tiny = ImageIO.read(new ByteArrayInputStream(HintImages.shrink(poster("png"), 16)));

		assertThat(tiny.getWidth()).isEqualTo(16);
		assertThat(tiny.getHeight()).isEqualTo(24);
	}

	@Test
	void posterIsDownloadedFromTmdbImagesWithoutTheApiToken() throws IOException {
		RestClient.Builder builder = RestClient.builder();
		MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
		HintImages images = new HintImages(builder);
		server.expect(requestTo("https://img.test/w92/abc.jpg"))
			.andExpect(MockRestRequestMatchers.headerDoesNotExist(HttpHeaders.AUTHORIZATION))
			.andRespond(withSuccess(poster("jpg"), MediaType.IMAGE_JPEG));

		byte[] png = images.shrunk("https://img.test/w92/abc.jpg", 6);

		assertThat(ImageIO.read(new ByteArrayInputStream(png)).getWidth()).isEqualTo(6);
		server.verify();
	}

	@Test
	void stillIsCroppedToItsCentreWithoutBlur() throws IOException {
		BufferedImage still = ImageIO.read(new ByteArrayInputStream(HintImages.crop(poster("png"))));

		assertThat(still.getWidth()).isEqualTo(37);
		assertThat(still.getHeight()).isEqualTo(76);
		// le haut du détail est blanc, le bas noir : rien n'est moyenné
		assertThat(new Color(still.getRGB(0, 0)).getGreen()).isGreaterThan(240);
		assertThat(new Color(still.getRGB(0, 75)).getGreen()).isLessThan(15);
	}
}
