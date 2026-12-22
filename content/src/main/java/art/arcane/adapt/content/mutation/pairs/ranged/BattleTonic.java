package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Brewing, third ability: an arrow hit on an enemy adds time back to every helpful potion effect you
 * drank, never past the length the potion gave. A drink is stamped when it is taken, so beacon and conduit effects of
 * the same type are never topped up.
 */
public final class BattleTonic extends PairAbility<BattleTonic.Config> {
  private static final Id SOURCE = Id.adapt("ranged/battle_tonic");
  private static final Id BOTTLE_FILL = Id.minecraft("item.bottle.fill");
  private static final int STAMP_LIMIT = 32;
  private final Map<UUID, Map<Id, Stamp>> drunk = playerState();

  public BattleTonic(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("honey_bottle"));
    BrewingDoses.onTake(SOURCE, (PlayerRef player, List<EffectInstance> effects) -> stamp(player, effects));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().refillTicksByLevel, level) / 20D, 1), 1);
    statLore(v, Format.f(byLevel(getConfig().regenerationBonusTicksByLevel, level) / 20D, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    if (!e.isCancelled() && getActiveLevel(e.player()) > 0) {
      stamp(e.player(), Brews.effects(e.item()));
    }
  }

  private void stamp(PlayerRef player, Collection<EffectInstance> effects) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Map<Id, Stamp> own = drunk.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    for (EffectInstance effect : effects) {
      if (effect.isInfinite() || Brews.instant(effect.type()) || !Brews.beneficial(effect.type()) || own.size() >= STAMP_LIMIT) {
        continue;
      }
      own.put(effect.type(), new Stamp(effect.durationTicks(), now + effect.durationTicks()));
      Id type = effect.type();
      AdaptApi.scheduler().runEntity(player, () -> settle(player, type, now), 1L);
    }
  }

  /** The drink's real length is what the player holds once it lands, which Master Distiller may have lengthened. */
  private void settle(PlayerRef player, Id type, long drankAt) {
    Map<Id, Stamp> own = drunk.get(player.uuid());
    Stamp stamp = own == null ? null : own.get(type);
    EffectInstance active = player.effect(type);
    if (stamp == null || active == null || active.ambient() || stamp.until() != drankAt + stamp.original()) {
      return;
    }
    int original = Math.max(stamp.original(), active.durationTicks());
    own.put(type, new Stamp(original, drankAt + original));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || !enemy(target) || getActiveLevel(player) <= 0
        || !drunk.containsKey(player.uuid())) {
      return;
    }
    fire(player, target, target.location(), Mutations.farmed(player, target), e);
  }

  private static boolean enemy(LivingRef target) {
    return target.isValid() && !target.isDead() && (target instanceof PlayerRef
        || target.has(EntityTrait.ENEMY) && target.tameOwner() == null);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target) || !canDamageTarget(player, target)) {
      return Outcome.MISSED;
    }
    Map<Id, Stamp> own = drunk.get(player.uuid());
    if (own == null) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().tick();
    int refill = byLevel(getConfig().refillTicksByLevel, use.level());
    int regeneration = byLevel(getConfig().regenerationBonusTicksByLevel, use.level());
    int topped = 0;
    Rgb tint = null;
    for (Map.Entry<Id, Stamp> entry : List.copyOf(own.entrySet())) {
      EffectInstance active = player.effect(entry.getKey());
      Stamp stamp = entry.getValue();
      if (active == null || active.ambient() || now >= stamp.until()) {
        own.remove(entry.getKey(), stamp);
        continue;
      }
      int add = refill + (Brews.REGENERATION.equals(entry.getKey()) ? regeneration : 0);
      int ticks = Math.min(stamp.original(), active.durationTicks() + add);
      if (ticks <= active.durationTicks()) {
        continue;
      }
      player.setEffectDuration(entry.getKey(), ticks);
      own.put(entry.getKey(), new Stamp(stamp.original(), now + ticks));
      tint = tint == null ? BrewFx.color(entry.getKey()) : tint;
      topped++;
    }
    if (topped == 0) {
      return Outcome.MISSED;
    }
    Rgb color = tint;
    cue(player, new FxCue(RangedPairCues.BATTLE_TONIC, FxArgs.builder().color("color", color).integer("count", topped)
            .number("height", player.height()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.particle(BrewFx.swirl(color), 6, 0D, player.height() * 0.5D, 0D, 0.3D, 0.05D)
            .sound(BOTTLE_FILL, 0.3F, 1.4F));
    return Outcome.QUIET;
  }

  private record Stamp(int original, long until) {
  }

  @ConfigDescription("Arrow hits on enemies add time back to the helpful potions you drank, up to the length they gave.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Ticks each hit adds back to every helpful potion effect you drank at levels 1, 2 and 3.", impact = "Higher values keep buffs up with fewer hits.")
    int[] refillTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Extra ticks each hit adds to Regeneration at levels 1, 2 and 3, still never past its drunk length.", impact = "Higher values keep Regeneration ticking longer.")
    int[] regenerationBonusTicksByLevel = {0, 0, 20};
  }
}
