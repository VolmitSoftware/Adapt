package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRegen;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/** Hunter leading Axes, second ability: a hit spends one Bark Hide layer to make Blood Frenzy's regeneration run longer. */
public final class BarkMend extends PairAbility<BarkMend.Config> {
  private static final double STACK_POINTS = 4D;

  public BarkMend(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
    requires(BloodFrenzy.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().extraTicksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player == null || !HunterKit.reacts(player, HunterRegen.ID) || !hasBark(player)) {
      return;
    }
    fire(player, null, null, false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!hasBark(player) || !HunterKit.boost(player, HunterKit.REGENERATION, 0, 1D,
        byLevel(getConfig().extraTicksByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    player.setAbsorption(Math.max(0D, player.absorption() - STACK_POINTS));
    cue(player.location().add(0D, 1D, 0D), FxCue.of(HunterPairCues.BARK_MEND), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
        .particle(Particles.HAPPY_VILLAGER, 6, 0.3D, 0.5D, 0.3D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  private static boolean hasBark(PlayerRef player) {
    Id key = AdaptAttributeService.get().modifierKey(AxeBarkHide.ID.toString(), "bark");
    return player.modifier(Attributes.MAX_ABSORPTION, key) != null && player.absorption() >= STACK_POINTS;
  }

  @ConfigDescription("A hit spends one Bark Hide layer to make Blood Frenzy's regeneration run longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Regeneration ticks added per spent layer at levels 1, 2 and 3.", impact = "Higher values heal longer from each layer.")
    int[] extraTicksByLevel = {20, 40, 60};

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
