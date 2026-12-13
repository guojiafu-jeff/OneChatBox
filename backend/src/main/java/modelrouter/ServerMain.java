/**
 * File Name: ServerMain.java
 * Description: Starts the application for real use: real models, the HTTP service, the chat page.
 */

package modelrouter;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import modelrouter.catalog.ModelCatalog;
import modelrouter.catalog.ModelSpec;
import modelrouter.catalog.PerImagePricing;
import modelrouter.catalog.PerSecondPricing;
import modelrouter.catalog.PerTokenPricing;
import modelrouter.catalog.PricingRule;
import modelrouter.core.Modality;
import modelrouter.core.Money;
import modelrouter.core.Tier;
import modelrouter.media.MediaStore;
import modelrouter.provider.ProviderRegistry;
import modelrouter.provider.SimulatedProvider;
import modelrouter.provider.openrouter.OpenRouterClient;
import modelrouter.provider.openrouter.OpenRouterImageProvider;
import modelrouter.provider.openrouter.OpenRouterTextProvider;
import modelrouter.provider.openrouter.OpenRouterVideoProvider;
import modelrouter.storage.Database;
import modelrouter.storage.DatabaseLedger;
import modelrouter.storage.DatabasePolicyStore;
import modelrouter.wallet.Accounts;
import modelrouter.web.WebServer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The second way to start the application, next to the console demo in Main.
 * It builds the same parts as Main, but with the catalog of real models, and puts the HTTP service
 * in front of the GenerationService so that the chat page can use it.
 * Which providers answer the requests is decided in registerProviders.
 * The ledger and the spending rules are kept in a database file, so the balance, the entries and
 * the rules are still there when the server is stopped and started again.
 */
public final class ServerMain {

    private static final Logger LOGGER = LogManager.getLogger(ServerMain.class);
    private static final String USER = "jeff";
    // The names of the providers. The offers in the catalog and the registrations use them.
    private static final String TEXT_PROVIDER = "openrouter-text";
    private static final String IMAGE_PROVIDER = "openrouter-image";
    private static final String VIDEO_PROVIDER = "openrouter-video";
    private static final String SIMULATED = "simulated";
    private static final int DEFAULT_PORT = 8080;
    private static final Path WEB_FOLDER = Path.of("web");
    private static final Path MEDIA_FOLDER = Path.of("data", "media");
    private static final Path DATABASE_FILE = Path.of("data", "modelrouter.db");
    // Both video models in the catalog accept exactly these lengths.
    private static final List<Integer> VIDEO_DURATIONS = List.of(4, 6, 8);

    private ServerMain() {
    }

    /**
     * Start the server and keep it running until the program is stopped with Ctrl+C.
     *
     * @param args not used
     * @throws IOException if the media folder cannot be created or the port is taken
     */
    public static void main(String[] args) throws IOException {
        MediaStore store = new MediaStore(MEDIA_FOLDER);
        ProviderRegistry providers = new ProviderRegistry(System::currentTimeMillis);
        boolean live = registerProviders(providers, store);
        Database database = new Database(DATABASE_FILE);
        Accounts accounts = new Accounts(new DatabaseLedger(database),
                new DatabasePolicyStore(database), System::currentTimeMillis);
        LOGGER.info("Ledger and spending rules: {}", DATABASE_FILE.toAbsolutePath());
        GenerationService service = new GenerationService(catalog(), providers, accounts);
        WebServer server = new WebServer(service, USER, WEB_FOLDER, MEDIA_FOLDER, live,
                VIDEO_DURATIONS);
        server.start(port());
        LOGGER.info("Chat page: http://localhost:{}  ({})", server.port(),
                live ? "real models through OpenRouter" : "no API key, simulated answers");
    }

    /**
     * Register the providers that answer the requests.
     * With an API key in the environment these are the real providers; without one it is the
     * simulated provider, so the page can be tried without spending anything.
     *
     * @param providers the registry to fill
     * @param store where the real providers keep pictures and videos
     * @return true when real providers were registered
     */
    private static boolean registerProviders(ProviderRegistry providers, MediaStore store) {
        // The key is read from the environment. It is never written in a file of the project.
        String apiKey = System.getenv("OPENROUTER_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            providers.register(new SimulatedProvider(SIMULATED));
            return false;
        }
        OpenRouterClient client = new OpenRouterClient(baseUrl(), apiKey);
        providers.register(new OpenRouterTextProvider(TEXT_PROVIDER, client));
        providers.register(new OpenRouterImageProvider(IMAGE_PROVIDER, client, store));
        providers.register(new OpenRouterVideoProvider(VIDEO_PROVIDER, client, store));
        return true;
    }

    /**
     * Build the catalog of real models.
     * The prices are the ones OpenRouter listed on 12/08/2026, so the wallet charges what the call
     * really costs. Changing a model means changing one line here.
     *
     * @return the catalog
     */
    private static ModelCatalog catalog() {
        return new ModelCatalog()
                .add(model("gpt-6-luna", "GPT-6 Luna", Modality.TEXT, Tier.SAVER,
                        new PerTokenPricing(Money.ofDollars("0.10"), Money.ofDollars("0.50")),
                        TEXT_PROVIDER, "openai/gpt-6-luna"))
                .add(model("gemini-4-hydrogen", "Gemini 4 Hydrogen", Modality.TEXT, Tier.BALANCED,
                        new PerTokenPricing(Money.ofDollars("1.50"), Money.ofDollars("7.50")),
                        TEXT_PROVIDER, "google/gemini-4-hydrogen"))
                .add(model("claude-opus-5.5", "Claude Opus 5.5", Modality.TEXT, Tier.BEST,
                        new PerTokenPricing(Money.ofDollars("4"), Money.ofDollars("20")),
                        TEXT_PROVIDER, "anthropic/claude-opus-5.5"))
                .add(model("seedream-5.5", "Seedream 5.5", Modality.IMAGE, Tier.BALANCED,
                        new PerImagePricing(Money.ofDollars("0.02")),
                        IMAGE_PROVIDER, "bytedance-seed/seedream-5-5"))
                .add(model("flux-3", "FLUX 3", Modality.IMAGE, Tier.BEST,
                        new PerImagePricing(Money.ofDollars("0.048")),
                        IMAGE_PROVIDER, "black-forest-labs/flux-3-image"))
                .add(model("veo-3.1-lite", "Veo 3.1 Lite", Modality.VIDEO, Tier.BALANCED,
                        new PerSecondPricing(Money.ofDollars("0.03")),
                        VIDEO_PROVIDER, "google/veo-3.1-lite"))
                .add(model("veo-3.1", "Veo 3.1", Modality.VIDEO, Tier.BEST,
                        new PerSecondPricing(Money.ofDollars("0.20")),
                        VIDEO_PROVIDER, "google/veo-3.1"));
    }

    /**
     * Describe one model that has two offers: the real provider first, the simulated one second.
     * Only one of the two is registered in a run, and the chain skips an offer whose provider is
     * not registered. So the same catalog works with and without an API key.
     *
     * @param id our own id for the model
     * @param name the name the page shows
     * @param modality what the model produces
     * @param tier the tier the model stands for
     * @param pricing how the model is charged
     * @param providerId the real provider that serves the model
     * @param upstreamModel the name that provider uses for the model
     * @return the catalog entry
     */
    private static ModelSpec model(String id, String name, Modality modality, Tier tier,
            PricingRule pricing, String providerId, String upstreamModel) {
        return new ModelSpec(id, name, modality, tier, pricing, List.of(
                new ModelSpec.Offer(providerId, upstreamModel),
                new ModelSpec.Offer(SIMULATED, upstreamModel)));
    }

    /**
     * Choose the address of OpenRouter's API.
     * OPENROUTER_BASE_URL replaces the default, for a regional host or for a test server.
     *
     * @return the base url
     */
    private static String baseUrl() {
        String custom = System.getenv("OPENROUTER_BASE_URL");
        return custom == null || custom.isBlank() ? OpenRouterClient.DEFAULT_BASE_URL : custom;
    }

    /**
     * Choose the port. The environment variable PORT replaces the default.
     *
     * @return the port to listen on
     */
    private static int port() {
        String custom = System.getenv("PORT");
        return custom == null || custom.isBlank() ? DEFAULT_PORT : Integer.parseInt(custom.trim());
    }

}
