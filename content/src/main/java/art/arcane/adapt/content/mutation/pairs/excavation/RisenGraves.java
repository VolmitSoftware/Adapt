package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationGraveDigger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading TragOul, first ability: a grave you dig up rises on your side, turning on the hostiles around it
 * instead of you, while you are under your limit of risen dead. It crumbles after a while. The servant is a plain
 * grave mob that never targets you, since Skeletal Servant's own servants come from its summon.
 */
public final class RisenGraves extends PairAbility<RisenGraves.Config> {
  private static final Rgb OWNER_EYES = new Rgb(90, 220, 140);
  private final Map<UUID, Set<UUID>> risen = new ConcurrentHashMap<>();
  private final Map<UUID, Long> graveReady = new ConcurrentHashMap<>();

  public RisenGraves(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().lastsTicksByLevel, level) * 50D, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || Mutations.farmed(e.block()) || !Graves.rolls(e, getConfig().graveChance)) {
      return;
    }
    long now = System.currentTimeMillis();
    if (graveReady.getOrDefault(player.uuid(), 0L) <= now && alive(player.uuid()) < getConfig().maxRisen) {
      graveReady.put(player.uuid(), now + getConfig().graveCooldownMillis);
      HudStatus.cooldown(player, this, getConfig().graveCooldownMillis);
      fire(player, null, e.block().location(), false, e.block());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    UUID digger = Graves.digger(e.entity());
    if (digger != null && e.target() != null && risen.getOrDefault(digger, Set.of()).contains(e.entity().uuid())
        && (e.target().uuid().equals(digger) || !Digging.hostile(e.target()))) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    long now = System.currentTimeMillis();
    graveReady.values().removeIf((Long until) -> until <= now);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef dug = context(BlockRef.class);
    PlayerRef player = use.player();
    if (dug == null) {
      return Outcome.MISSED;
    }
    EntityRef servant = Graves.raise(this, player, dug.location(), false);
    if (servant == null) {
      return Outcome.MISSED;
    }
    risen.computeIfAbsent(player.uuid(), (UUID id) -> ConcurrentHashMap.newKeySet()).add(servant.uuid());
    ExcavationGraveDigger.rise(servant, null);
    ExcavationFidelity.layer(servant, "soil_crust", 0, OWNER_EYES, byLevel(getConfig().lastsTicksByLevel, use.level()));
    LivingRef prey = nearestHostile(servant);
    if (prey != null && servant instanceof MobRef mob) {
      mob.setTarget(prey);
    }
    AdaptApi.scheduler().runEntity(servant, () -> {
      risen.getOrDefault(player.uuid(), Set.of()).remove(servant.uuid());
      if (servant.isValid()) {
        ExcavationFidelity.cue(this, servant.location(), "grave_return", FxArgs.builder()
                .number("height", servant.height()).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> fx.particle(Particles.ASH, 12, 0, 0.5D, 0, 0.3D, 0.02D));
        servant.remove();
      }
    }, byLevel(getConfig().lastsTicksByLevel, use.level()));
    return Outcome.INSTANT;
  }

  private int alive(UUID player) {
    Set<UUID> mine = risen.get(player);
    return mine == null ? 0 : mine.size();
  }

  private LivingRef nearestHostile(EntityRef servant) {
    double radius = getConfig().huntRadius;
    LivingRef best = null;
    double bestDistance = radius * radius;
    for (EntityRef entity : servant.world().nearbyEntities(servant.location().position(), radius, radius, radius)) {
      if (entity instanceof LivingRef living && !living.uuid().equals(servant.uuid()) && Digging.hostile(living)
          && Graves.digger(living) == null) {
        double distance = living.location().distanceSquared(servant.location());
        if (distance <= bestDistance) {
          best = living;
          bestDistance = distance;
        }
      }
    }
    return best;
  }

  @ConfigDescription("Graves you dig rise on your side and crumble after a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance an earthen shovel dig opens a grave.", impact = "Higher values raise more of the dead.")
    double graveChance = 0.03D;
    @ConfigDoc(value = "Milliseconds between graves for one player.", impact = "Higher values space graves out.")
    long graveCooldownMillis = 20_000L;
    @ConfigDoc(value = "Ticks a risen grave mob stays before it crumbles at levels 1, 2 and 3.", impact = "Higher values keep it fighting longer.")
    int[] lastsTicksByLevel = {600, 900, 1200};
    @ConfigDoc(value = "Most risen grave mobs one player can have at once.", impact = "Higher values allow a bigger escort.")
    int maxRisen = 2;
    @ConfigDoc(value = "Blocks around the grave a risen mob looks for prey.", impact = "Higher values send it after farther hostiles.")
    double huntRadius = 12D;
  }
}
