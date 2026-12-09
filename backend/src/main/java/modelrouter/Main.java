/**
 * File Name: Main.java
 * Description: Console demo: five requests go through GenerationService, then the ledger is shown.
 */

package modelrouter;

import java.util.List;
import modelrouter.catalog.ModelCatalog;
import modelrouter.catalog.ModelSpec;
import modelrouter.catalog.PerImagePricing;
import modelrouter.catalog.PerSecondPricing;
import modelrouter.catalog.PerTokenPricing;
import modelrouter.core.GenerationRequest;
import modelrouter.core.GenerationResult;
import modelrouter.core.Modality;
import modelrouter.core.Money;
import modelrouter.core.Tier;
import modelrouter.provider.ProviderRegistry;
import modelrouter.provider.SimulatedProvider;
import modelrouter.wallet.Accounts;
import modelrouter.wallet.InMemoryLedger;
import modelrouter.wallet.LedgerEntry;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * A short console demo of the backend.
 * It stands where a user interface would stand: every call goes through GenerationService.
 * The providers are simulated, so the demo needs no network and no key.
 */
public final class Main {

  private static final Logger LOGGER = LogManager.getLogger(Main.class);
  private static final String USER = "jeff";

  /**
   * Run the demo: text, an image, a video that needs a confirmation, a failover and a rejection.
   *
   * @param args not used
   */
  public static void main(String[] args) {
    SimulatedProvider alpha = new SimulatedProvider("alpha");
    SimulatedProvider beta = new SimulatedProvider("beta");
    ProviderRegistry providers = new ProviderRegistry(System::currentTimeMillis);
    providers.register(alpha);
    providers.register(beta);
    List<ModelSpec.Offer> offers = List.of(
            new ModelSpec.Offer("alpha", "a-model"), new ModelSpec.Offer("beta", "b-model"));
    ModelCatalog catalog = new ModelCatalog()
            .add(new ModelSpec("text-balanced", "Text Balanced", Modality.TEXT, Tier.BALANCED,
                    new PerTokenPricing(Money.ofDollars("3"), Money.ofDollars("15")), offers))
            .add(new ModelSpec("image-best", "Image Best", Modality.IMAGE, Tier.BEST,
                    new PerImagePricing(Money.ofDollars("0.08")), offers))
            .add(new ModelSpec("video-balanced", "Video Balanced", Modality.VIDEO,
                    Tier.BALANCED, new PerSecondPricing(Money.ofDollars("0.24")), offers));
    Accounts accounts = new Accounts(new InMemoryLedger(), System::currentTimeMillis);
    GenerationService service = new GenerationService(catalog, providers, accounts);
    service.topUp(USER, Money.ofDollars("5.00"));

    LOGGER.info("1. Text: no quote, the words arrive one by one, charged by the tokens used");
    send(service, GenerationRequest.builder(USER, Modality.TEXT, "hello world").build());

    LOGGER.info("2. Image: the price is known before sending, and the charge equals the quote");
    GenerationRequest image = GenerationRequest.builder(USER, Modality.IMAGE, "a red bike")
            .tier(Tier.BEST).build();
    LOGGER.info("   quote: {}", service.quote(image).orElse(Money.ZERO));
    send(service, image);

    LOGGER.info("3. Video above the confirmation line: asks first, runs once confirmed");
    send(service, GenerationRequest.builder(USER, Modality.VIDEO, "a sunrise").build());
    send(service, GenerationRequest.builder(USER, Modality.VIDEO, "a sunrise")
            .confirmed(true).build());

    LOGGER.info("4. Provider alpha is down: beta takes over and the user is charged once");
    alpha.failNextCalls(1);
    send(service, GenerationRequest.builder(USER, Modality.TEXT, "hello again").build());

    LOGGER.info("5. A video the balance cannot cover: rejected, nothing is charged");
    send(service, GenerationRequest.builder(USER, Modality.VIDEO, "a long film")
            .durationSeconds(20).confirmed(true).build());

    LOGGER.info("Balance: {}", service.balanceOf(USER));
    for (LedgerEntry entry : service.ledgerOf(USER)) {
      LOGGER.info("   {} {} {} {}",
              entry.type(), entry.amount(), entry.modelId(), entry.providerId());
    }
  }

  /**
   * Send one request and log what came back.
   *
   * @param service the entry of the backend
   * @param request the request to send
   */
  private static void send(GenerationService service, GenerationRequest request) {
    GenerationResult result = service.generate(request,
            text -> LOGGER.info("   chunk: {}", text));
    LOGGER.info("   {} model={} provider={} cost={} reason={}", result.status(),
            result.modelId(), result.providerId(), result.cost(), result.reason());
  }

}
