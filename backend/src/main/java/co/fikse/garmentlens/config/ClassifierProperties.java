package co.fikse.garmentlens.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.classifier")
public record ClassifierProperties(
        String mode,
        Anthropic anthropic
) {

    public record Anthropic(
            String apiKey,
            String model,
            int timeoutSeconds
    ) {
    }
}
