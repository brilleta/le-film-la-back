package com.lefilmla.back.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.common.config.SaslConfigs;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.StreamsBuilderFactoryBean;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Le profil prod (VPS Dokploy, Kafka du compose) ne doit rien imposer de SASL : le client reste en PLAINTEXT.
 * Sans conteneur Kafka exprès : ses {@code KafkaConnectionDetails} (@ServiceConnection) imposeraient PLAINTEXT
 * et masqueraient le profil. Listeners, Kafka Streams et création de topics désactivés : aucune connexion n'est tentée.
 */
@SpringBootTest(properties = { "spring.kafka.bootstrap-servers=kafka.invalid:9092",
		"spring.kafka.listener.auto-startup=false", "spring.kafka.admin.auto-create=false",
		"spring.kafka.streams.auto-startup=false" })
@ActiveProfiles("prod")
@Import(ProdProfileTest.PostgresOnly.class)
class ProdProfileTest {

	@TestConfiguration(proxyBeanMethods = false)
	static class PostgresOnly {

		@Bean
		@ServiceConnection
		PostgreSQLContainer postgresContainer() {
			return new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));
		}
	}

	@Autowired
	ProducerFactory<String, String> producerFactory;

	@Autowired
	ConsumerFactory<String, String> consumerFactory;

	@Autowired
	StreamsBuilderFactoryBean streamsBuilderFactoryBean;

	@Test
	void producerConsumerAndStreamsStayInPlaintextWithoutSasl() {
		for (Map<Object, Object> config : new Map[] { producerFactory.getConfigurationProperties(),
				consumerFactory.getConfigurationProperties(), streamsBuilderFactoryBean.getStreamsConfiguration() }) {
			assertThat(config.getOrDefault(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, "PLAINTEXT"))
				.isEqualTo("PLAINTEXT");
			assertThat(config).doesNotContainKey(SaslConfigs.SASL_JAAS_CONFIG);
		}
	}
}
