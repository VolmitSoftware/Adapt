package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Hunter leading Brewing, second ability: a hit that drops you below half health makes you drink the first healing or
 * regeneration potion in your hotbar, without stopping to do it.
 */
public final class ReflexSwig extends PairAbility<ReflexSwig.Config> {
  private static final Set<String> HEALING = Set.of("healing", "strong_healing");
  private static final Set<String> REGENERATION = Set.of("regeneration", "long_regeneration", "strong_regeneration");
  private static final Id POTION = Id.minecraft("potion");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");

  public ReflexSwig(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().healthFraction, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player != null && player.health() - e.finalDamage() > 0D
        && player.health() - e.finalDamage() < player.maxHealth() * getConfig().healthFraction && slot(player) >= 0) {
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int slot = slot(player);
    if (slot < 0) {
      return Outcome.MISSED;
    }
    ItemRef potion = player.inventory().item(slot);
    String kind = potion.potionContents().map(PotionContents::potion).map(Id::path).orElse("");
    if (HEALING.contains(kind)) {
      player.heal(kind.startsWith("strong") ? 8D : 4D);
    } else {
      int ticks = kind.startsWith("long") ? 1800 : kind.startsWith("strong") ? 440 : 900;
      player.addEffect(EffectInstance.of(HunterKit.REGENERATION, ticks, kind.startsWith("strong") ? 1 : 0));
    }
    for (EffectInstance effect : potion.potionContents().map(PotionContents::customEffects).orElse(List.of())) {
      player.addEffect(effect);
    }
    player.inventory().setItem(slot, potion.amount() <= 1 ? AdaptApi.platform().host().items().create(GLASS_BOTTLE)
        : potion.copyWithAmount(potion.amount() - 1));
    cue(player.location().add(0D, 1D, 0D), FxCue.of(HunterFidelity.CUE_REFLEX_SWIG), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.HEART, 3, 0.3D));
    return Outcome.INSTANT;
  }

  /** The first hotbar slot holding a healing or regeneration potion, or -1. */
  private static int slot(PlayerRef player) {
    for (int slot = 0; slot < 9; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item == null || item.isEmpty() || !POTION.equals(item.type())) {
        continue;
      }
      Optional<PotionContents> contents = item.potionContents();
      String kind = contents.map(PotionContents::potion).map(Id::path).orElse("");
      if (HEALING.contains(kind) || REGENERATION.contains(kind) || contents.map(PotionContents::customEffects)
          .orElse(List.of()).stream().anyMatch((EffectInstance effect) -> INSTANT_HEALTH.equals(effect.type())
              || HunterKit.REGENERATION.equals(effect.type()))) {
        return slot;
      }
    }
    return -1;
  }

  @ConfigDescription("A hit below half health makes you drink the first healing or regeneration potion in your hotbar.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your health a hit must drop you below.", impact = "Higher values drink potions sooner.")
    double healthFraction = 0.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
