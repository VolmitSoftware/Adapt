package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Blocking, first ability: drinking a harmful brew of yours with a shield in hand coats the shield
 * instead of you, and your next blocked hits put the effect on the attacker.
 */
public final class CoatedRim extends PairAbility<CoatedRim.Config> {
  private final Map<UUID, Coating> coatings = new ConcurrentHashMap<>();

  public CoatedRim(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level)), 1);
    statLore(v, Format.duration(byLevel(getConfig().effectMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !BlockingShields.held(this, player)
        || !Brews.brewedBy(e.item(), player) || !Brews.anyHarmful(Brews.effects(e.item()))) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || coatings.isEmpty() || !(e.damager() instanceof LivingRef attacker)) {
      return;
    }
    PlayerRef blocker = BlockingShields.blocker(this, e);
    Coating coating = blocker == null ? null : coatings.get(blocker.uuid());
    if (coating == null || attacker.uuid().equals(blocker.uuid())) {
      return;
    }
    for (EffectInstance effect : coating.effects()) {
      Brews.give(attacker, effect);
    }
    if (coating.blocks() <= 1) {
      coatings.remove(blocker.uuid(), coating);
    } else {
      coatings.put(blocker.uuid(), new Coating(coating.effects(), coating.blocks() - 1));
    }
    cue(attacker.location().add(0D, 1D, 0D), new FxCue(BrewingDeclarations.Cues.COAT_PASS,
            FxArgs.builder().vector("from", blocker.location().add(0D, 1D, 0D).position())
                .integer("left", Math.max(0, coating.blocks() - 1)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, blocker,
        (FxEmitter fallback) -> fallback.particle(Particles.WITCH, 8, 0.3D, 0.4D, 0.3D, 0D, 0D));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    coatings.remove(e.player().uuid());
  }

  public static final Id COAT_LAYER = LayerLook.declare(Id.adapt("brewing/coated_rim"), LayerLook.pips(0x7FD37A));

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int ticks = (int) (byLevel(getConfig().effectMillisByLevel, use.level()) / 50L);
    List<EffectInstance> coat = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(e.item())) {
      if (Brews.harmful(effect.type())) {
        coat.add(Brews.instant(effect.type()) ? effect : Brews.withDuration(effect, ticks));
      }
    }
    e.setItem(Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("water")));
    coatings.put(use.player().uuid(), new Coating(List.copyOf(coat), byLevel(getConfig().blocksByLevel, use.level())));
    Brews.mark(use.player(), AdaptIds.Effects.COATED_RIM, ticks, byLevel(getConfig().blocksByLevel, use.level()));
    LayerPort layers = LayerPort.current();
    if (layers.available()) {
      layers.show(use.player(), LayerSpec.of(COAT_LAYER).value(byLevel(getConfig().blocksByLevel, use.level()))
          .tint(Rgb.of(0x6FA84B)).forTicks(ticks));
    }
    cue(use.player(), new FxCue(BrewingDeclarations.Cues.COAT_APPLY,
            FxArgs.builder().vector("direction", use.player().location().direction()).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
            .particle(Particles.WITCH, 10, 0.3D, 0.3D, 0.3D, 0D, 0D));
    return Outcome.INSTANT;
  }

  /** The effects a shield carries and the blocked hits left to pass them on. */
  record Coating(List<EffectInstance> effects, int blocks) {
  }

  @ConfigDescription("A harmful brew drunk with a shield out coats the shield and poisons your next blocked attackers.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocked hits one coating lasts at levels 1, 2 and 3.", impact = "Higher values coat more attackers.")
    int[] blocksByLevel = {2, 3, 4};
    @ConfigDoc(value = "How long the coated effect lasts on an attacker at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep attackers affected longer.")
    long[] effectMillisByLevel = {3_000L, 4_000L, 5_000L};
  }
}
