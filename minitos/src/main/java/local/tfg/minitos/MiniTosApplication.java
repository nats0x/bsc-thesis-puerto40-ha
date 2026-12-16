package local.tfg.minitos;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.backoff.FixedBackOff;

/**
 * This class represents the entry point of the mini-TOS.
 */
@SpringBootApplication
@EnableScheduling
public class MiniTosApplication {

    /** Milliseconds between two retries of a confirmation */
    private static final long ESPERA_REINTENTO_MS = 2000L;

    /** Maximum retries of a confirmation (10 minutes) */
    private static final long REINTENTOS = 300L;

    /**
     * Constructor of the MiniTosApplication class
     */
    public MiniTosApplication() {
    }

    /**
     * Runs the application
     * @param args Command line arguments
     */
    public static void main(String[] args) {
        SpringApplication.run(MiniTosApplication.class, args);
    }

    /**
     * Returns the retry policy for the confirmations that fail
     * @return Error handler of the Kafka listener
     */
    @Bean
    public DefaultErrorHandler reintentosDeConfirmaciones() {
        return new DefaultErrorHandler(new FixedBackOff(ESPERA_REINTENTO_MS, REINTENTOS));
    }
}