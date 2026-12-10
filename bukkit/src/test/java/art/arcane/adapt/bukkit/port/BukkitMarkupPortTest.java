package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.FrameCodec;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.content.adaptation.brewing.upgraded.AlchemistsBandolier;
import art.arcane.adapt.content.adaptation.brewing.upgraded.MasterDistiller;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.notification.HudPriority;
import art.arcane.adapt.localization.MarkupPort;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BukkitMarkupPortTest {
  @TempDir
  Path data;
  @Test
  void noticeComponentsCarryTranslationsButDoNotPromoteBareOrEscapedKeys() {
    var port = new BukkitMarkupPort();
    String key = "item.minecraft.potion.effect.swiftness";
    String translation = "<lang:" + key + ">";
    String json = port.noticeComponentJson("§bActive: " + translation + " (1/3)");
    assertThat(json).contains("\"translate\":\"" + key + "\"");
    assertThat(GsonComponentSerializer.gson().deserialize(json).children()).isNotEmpty();

    assertThat(port.noticeComponentJson("§bActive: " + key + " (1/3)")).isNull();
    assertThat(port.noticeComponentJson("§bActive: " + port.escapeTags(translation) + " (1/3)")).isNull();
  }
  @Test
  void bandolierLoadAndCyclePublishTheLocalizedNoticeOverTheHudCodec() throws Exception {
    Id swiftness = Id.minecraft("swiftness");
    String key = "item.minecraft.potion.effect.swiftness";
    TestPlatform platform = TestPlatform.builder(data).build();
    platform.host().potion(swiftness, EffectInstance.of(Id.minecraft("speed"), 3600, 0));
    var player = platform.player("Alchemist", 0.5D, 61D, 0.5D);
    try (TestAdapt adapt = TestAdapt.start(platform, List.of(SkillBrewing.class, SkillSwords.class))) {
      var profile = adapt.join(player);
      var kit = new MutationKit(adapt, profile);
      kit.mutate("brewing", "swords");
      var distiller = SkillHost.of(kit.registry().getSkill("brewing")).getUpgrades().stream()
          .filter(MasterDistiller.class::isInstance).map(MasterDistiller.class::cast).findFirst().orElseThrow();
      profile.getData().getSkillLine("brewing").setAdaptation(distiller, 1);
      var bandolier = (AlchemistsBandolier) distiller.getTools().getFirst();
      player.holding(bandolier.create(new AlchemistsBandolier.Data()));

      AdaptPorts.install(MarkupPort.class, new BukkitMarkupPort());
      AdaptHud.start();
      var link = new RecordingHudLink();
      ClientHud.install(link);
      link.grant(player.uuid(), ClientProtocol.HUD);
      try {
        String label = "QA [brew] <potion> &a \\ Tränkchen 雨 " + key;
        String authored = MiniMessage.miniMessage().serialize(Component.text(label));
        for (PotionContents contents : List.of(PotionContents.of(swiftness), PotionContents.of(swiftness).withName(authored))) {
          var potion = new FakeItem(Id.minecraft("potion"), 1);
          potion.setPotionContents(contents);
          player.inventory().setOffHand(potion);
          bandolier.use(new ToolUse(player, player.inventory().mainHand(), 1,
              InteractAction.RIGHT_CLICK_AIR, null, null, null));
          assertThat(player.inventory().offHand().isEmpty()).isTrue();
        }
        bandolier.cycle(player, player.inventory().heldSlot(), 1);

        List<ServerFrame.HudPublish> notices = link.frames().stream().filter(ServerFrame.HudPublish.class::isInstance)
            .map(ServerFrame.HudPublish.class::cast).filter(frame -> frame.purpose().equals("adapt:notice")).toList();
        assertThat(notices).hasSize(3);
        var loaded = decode(notices.getFirst(), ClientProtocol.VERSION);
        var named = decode(notices.get(1), ClientProtocol.VERSION);
        var cycled = decode(notices.getLast(), ClientProtocol.VERSION);
        assertThat(loaded.componentJson()).contains("\"translate\":\"" + key + "\"", "Active:", "(1/1)");
        assertThat(named.componentJson()).doesNotContain("\"translate\"");
        assertThat(PlainTextComponentSerializer.plainText().serialize(
            GsonComponentSerializer.gson().deserialize(named.componentJson()))).isEqualTo("Active: " + label + " (2/2)");
        assertThat(cycled.componentJson()).contains("\"translate\":\"" + key + "\"", "Active:", "(1/2)");
        assertThat(cycled.priority()).isEqualTo(HudPriority.NOTICE);
        assertThat(cycled.ttlMillis()).isEqualTo(2500L);
        var older = decode(notices.getLast(), ClientProtocol.HUD_COMPONENT_VERSION - 1);
        assertThat(older.componentJson()).isNull();
        assertThat(older.text()).isEqualTo(cycled.text()).contains(key, "(1/2)");
      } finally {
        AdaptHud.stop();
        ClientHud.uninstall();
        AdaptPorts.uninstall(MarkupPort.class);
      }
    }
  }

  private static ServerFrame.HudPublish decode(ServerFrame.HudPublish frame, int version) throws Exception {
    return (ServerFrame.HudPublish) FrameCodec.decodeServer(FrameCodec.encodeServer(frame, version), version);
  }

}
