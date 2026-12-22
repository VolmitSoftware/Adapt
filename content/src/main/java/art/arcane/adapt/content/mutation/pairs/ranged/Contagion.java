package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Ranged leading Brewing, second ability: an arrow kill on a creature carrying harmful effects you applied bursts each
 * of them onto the creatures around it, at the time they had left. Creatures the burst doses carry the effects as
 * yours, so their deaths to your arrows burst again until the chain reaches its cap.
 */
public final class Contagion extends PairAbility<Contagion.Config> {
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");

  public Contagion(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().chainCapByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    PlayerRef archer = ArrowShots.owner(e.directDamager(), getConfig().projectiles);
    if (e.platformCancelled() || killer == null || archer == null || !killer.uuid().equals(archer.uuid())
        || e.entity().uuid().equals(killer.uuid()) || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, e.entity(), e.entity().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent death = context(EntityDeathEvent.class);
    if (death == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef body = death.entity();
    int cap = byLevel(getConfig().chainCapByLevel, use.level());
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    TreeMap<Integer, List<EffectInstance>> byChain = new TreeMap<>();
    for (EffectInstance effect : body.effects()) {
      if (effect.isInfinite() || !PotionDoses.harmful(effect) || !player.uuid().equals(EffectOwners.owner(body, effect.type()))) {
        continue;
      }
      int chain = EffectOwners.chain(body, effect.type());
      if (chain >= 0 && chain < cap && effect.durationTicks() > 0) {
        byChain.computeIfAbsent(chain, (Integer ignored) -> new ArrayList<>()).add(effect);
      }
    }
    if (byChain.isEmpty()) {
      return Outcome.MISSED;
    }
    Loc at = body.location().add(0D, body.height() * 0.5D, 0D);
    int reached = 0;
    for (Map.Entry<Integer, List<EffectInstance>> group : byChain.entrySet()) {
      reached += burst(player, body, at, radius, group.getKey(), group.getValue());
    }
    List<EffectInstance> all = new ArrayList<>();
    byChain.values().forEach(all::addAll);
    int links = byChain.firstKey() + 1;
    Rgb tint = BrewFx.color(all.get(0).type());
    cue(at, new FxCue(RangedPairCues.CONTAGION, FxArgs.builder().color("color", tint).number("radius", radius)
            .integer("chain", links).integer("reached", reached).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.particle(BrewFx.swirl(tint), 24, 0D, 0D, 0D, radius * 0.4D, 0.1D)
            .sound(SPLASH_BREAK, 0.8F, 1F));
    return Outcome.QUIET;
  }

  private int burst(PlayerRef player, LivingRef body, Loc at, double radius, int chain, List<EffectInstance> effects) {
    Map<UUID, Map<Id, Integer>> before = new HashMap<>();
    List<LivingRef> near = new ArrayList<>();
    int reached = PotionDoses.splash(this, player, at, effects, radius, 1D, (LivingRef living) -> {
      if (living.uuid().equals(body.uuid())) {
        return true;
      }
      near.add(living);
      Map<Id, Integer> chains = new HashMap<>();
      for (EffectInstance effect : effects) {
        chains.put(effect.type(), player.uuid().equals(EffectOwners.owner(living, effect.type()))
            ? EffectOwners.chain(living, effect.type()) : 0);
      }
      before.put(living.uuid(), chains);
      return false;
    });
    for (LivingRef living : near) {
      for (EffectInstance effect : effects) {
        if (living.hasEffect(effect.type()) && player.uuid().equals(EffectOwners.owner(living, effect.type()))
            && EffectOwners.chain(living, effect.type()) == 0) {
          int kept = before.get(living.uuid()).get(effect.type());
          EffectOwners.record(living, effect.type(), player.uuid(), Math.max(chain + 1, kept));
        }
      }
    }
    return reached;
  }

  @ConfigDescription("An arrow kill on a creature carrying your harmful potion effects bursts them onto the creatures around it, and those burst in turn.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Blocks around the body each burst reaches at levels 1, 2 and 3.", impact = "Higher values spread the effects to more creatures.")
    double[] radiusByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "How many bursts one chain can make at levels 1, 2 and 3.", impact = "Higher values let a pack keep spreading longer.")
    int[] chainCapByLevel = {3, 5, 8};
  }
}
