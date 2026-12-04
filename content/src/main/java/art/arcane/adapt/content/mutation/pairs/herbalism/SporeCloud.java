package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSporeBloom;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Herbalism leading Brewing, third ability: a Spore Bloom made with a lingering potion in the off hand leaves that
 * potion's cloud hanging over the bloomed ground for a while. The bottle is used up.
 */
public final class SporeCloud extends PairAbility<SporeCloud.Config> {
  private static final double CLOUD_HEIGHT = 1.5D;
  private static final Rgb SPORE_GREEN = new Rgb(120, 170, 90);
  private static final Id LINGERING = Id.minecraft("lingering_potion");
  private static final int PULSE_TICKS = 20;

  public SporeCloud(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
    requires(HerbalismSporeBloom.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().cloudMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    ItemRef off = player.inventory().offHand();
    if (getActiveLevel(player) > 0 && off != null && !off.isEmpty() && LINGERING.equals(off.type())) {
      HerbalismBlooms.whenBloomed(e, (BlockRef floor) -> fire(player, null, floor.center(), false, floor));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef floor = context(BlockRef.class);
    PlayerRef player = use.player();
    ItemRef off = player.inventory().offHand();
    if (floor == null || off == null || off.isEmpty() || !LINGERING.equals(off.type())) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = effects(off);
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    ItemRef rest = off.copy();
    rest.setAmount(off.amount() - 1);
    player.inventory().setOffHand(rest.amount() > 0 ? rest : AdaptApi.platform().host().items().empty());
    int pulses = (int) Math.max(1L, byLevel(getConfig().cloudMillisByLevel, use.level()) / (PULSE_TICKS * 50L));
    Rgb tint = off.potionContents().map(PotionContents::color).orElse(null);
    if (tint == null) {
      tint = SPORE_GREEN;
    }
    int ticks = pulses * PULSE_TICKS;
    if (StealthFx.openSmoke(this, floor.center(), FieldSpec.builder(AdaptIds.EntityStyles.SMOKE, getConfig().radius)
        .shape(FieldSpec.Shape.CYLINDER, CLOUD_HEIGHT).lifetimeTicks(ticks).owner(player), getConfig().radius, ticks,
        FxArgs.builder().color("tint", tint).number("height", CLOUD_HEIGHT).build(), player).isPresent()) {
      Fx.cue(this, floor.center().add(0D, 0.6D, 0D), new FxCue(HerbalismFidelity.cueId("spore_cloud"), FxArgs.EMPTY),
          FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          });
    }
    pulse(player, floor.center().add(0D, 0.5D, 0D), effects, pulses, new HashSet<>());
    return Outcome.lasting(player, pulses * PULSE_TICKS);
  }

  private void pulse(PlayerRef player, Loc center, List<EffectInstance> effects, int left, Set<UUID> struck) {
    if (left <= 0) {
      return;
    }
    double radius = getConfig().radius;
    RegistryLookup registries = AdaptApi.platform().host().registries();
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, 1.5D, radius)) {
      if (!(entity instanceof LivingRef living) || living.isDead() || living.uuid().equals(player.uuid())) {
        continue;
      }
      boolean mayHarm = canDamageTarget(player, living);
      for (EffectInstance effect : effects) {
        if (!mayHarm && registries.effectCategory(effect.type()) == EffectCategory.HARMFUL) {
          continue;
        }
        if (registries.isInstantEffect(effect.type())) {
          if (!struck.contains(living.uuid())) {
            living.addEffect(effect);
          }
        } else {
          living.addEffect(EffectInstance.of(effect.type(), Math.max(PULSE_TICKS * 2, effect.durationTicks() / 4),
              effect.amplifier()));
        }
      }
      struck.add(living.uuid());
    }
    HerbalismFidelity.cue(this, center, "cloud_pulse", FxArgs.builder().number("radius", radius).build(),
        FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
          NatureLooks.creepRig(this, center, radius * 0.4D, radius, 16, Id.minecraft("mycelium"), FxKind.AESTHETIC, player);
          fx.particle(Particles.WITCH, 6, radius * 0.5D, 0.2D, radius * 0.5D, 0D, 0.01D);
        });
    AdaptApi.scheduler().runAt(center, () -> pulse(player, center, effects, left - 1, struck), PULSE_TICKS);
  }

  private static List<EffectInstance> effects(ItemRef potion) {
    PotionContents contents = potion.potionContents().orElse(PotionContents.EMPTY);
    List<EffectInstance> effects = new ArrayList<>(contents.customEffects());
    if (contents.potion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(contents.potion()));
    }
    return effects;
  }

  @ConfigDescription("A Spore Bloom made with a lingering potion in the off hand leaves the potion's cloud over the bloom.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the cloud hangs at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the cloud working longer.")
    long[] cloudMillisByLevel = {5_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "Reach of the cloud around the bloom's center, in blocks.", impact = "Higher values catch more of the bloomed ground.")
    double radius = 3D;
  }
}
