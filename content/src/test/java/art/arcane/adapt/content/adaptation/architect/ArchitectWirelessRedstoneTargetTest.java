package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.localization.BuiltInText;
import art.arcane.volmlib.util.localization.TextValue;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ArchitectWirelessRedstoneTargetTest {
  private static final Path REMOTE_SOURCE = Path.of(
      "src/main/java/art/arcane/adapt/content/adaptation/architect/ArchitectWirelessRedstone.java"
  );
  @Test
  void bindingOutputAndSuccessEffectsRequireAnAllowedPayment() throws IOException {
    assertThat(ArchitectWirelessRedstone.shouldCreateProviderBoundOutput(true, false))
        .isTrue();
    assertThat(ArchitectWirelessRedstone.shouldCreateProviderBoundOutput(true, true))
        .isFalse();
    assertThat(ArchitectWirelessRedstone.shouldCreateProviderBoundOutput(false, false))
        .isFalse();

    String source = Files.readString(REMOTE_SOURCE);
    String linkTorch = method(source, "private void linkTorch", "private void handleRightClick");
    int payment = linkTorch.indexOf("boolean paymentAllowed = payItemCost");
    int denied = linkTorch.indexOf("if (!paymentAllowed)");
    int providerOutput = linkTorch.indexOf("shouldCreateProviderBoundOutput");
    int successFx = linkTorch.indexOf("Loc targetCenter");

    assertThat(payment).isGreaterThanOrEqualTo(0);
    assertThat(denied).isGreaterThan(payment);
    assertThat(providerOutput).isGreaterThan(denied);
    assertThat(successFx).isGreaterThan(providerOutput);
  }

  @Test
  void usageLineExplainsLinkingAndItemLoreHoldsNoControls() {
    String usage = ((TextValue) BuiltInText.catalog().require("adapt.architect.wireless_redstone.usage").englishValue())
        .template();
    String linked = ((TextValue) BuiltInText.catalog().require("adapt.items.bound_redstone_torch.linked").englishValue())
        .template();
    String unlinked = ((TextValue) BuiltInText.catalog().require("adapt.items.bound_redstone_torch.unlinked")
        .englishValue()).template();

    assertThat(usage).contains("block face", "pulse");
    assertThat(linked).contains("{x}", "{y}", "{z}");
    assertThat(linked + " " + unlinked).doesNotContainIgnoringCase("click").doesNotContainIgnoringCase("shift")
        .doesNotContainIgnoringCase("sneak");
  }

  private static String method(String source, String startMarker, String endMarker) {
    int start = source.indexOf(startMarker);
    int end = source.indexOf(endMarker, start);
    if (start < 0 || end < 0) {
      throw new IllegalArgumentException("Missing method markers: " + startMarker + ", " + endMarker);
    }
    return source.substring(start, end);
  }
}
