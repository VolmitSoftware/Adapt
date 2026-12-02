package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Taming, first ability: an arrow hit marks its target as Alpha's Command does, without a bone, and
 * your nearby wolves, cats and llamas chase it for a few seconds with extra attack damage.
 */
public final class MarkingShot extends PairAbility<MarkingShot.Config> {
  private static final Set<Id> PETS = Set.of(Id.minecraft("wolf"), Id.minecraft("cat"), Id.minecraft("llama"),
      Id.minecraft("trader_llama"));
  private static final int MARK_LIMIT = 256;
  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();

  public MarkingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glow_ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().petsByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().chaseTicksByLevel, level) * 50D, 1), 2);
    statLore(v, Format.f(byLevel(getConfig().bonusDamageByLevel, level), 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || player.uuid().equals(target.tameOwner())
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false);
  }

  @Handle(priority = EventPriority.HIGH)
  public void bite(EntityDamageByEntityEvent e) {
    Mark mark = marks.get(e.damager().uuid());
    if (mark == null || e.isCancelled()) {
      return;
    }
    if (AdaptApi.clock().tick() > mark.untilTick()) {
      marks.remove(e.damager().uuid());
      return;
    }
    if (mark.target().equals(e.entity().uuid())) {
      e.setDamage(e.damage() + mark.bonus());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target) || !canDamageTarget(player, target)) {
      return Outcome.MISSED;
    }
    double reach = getConfig().petReach;
    List<MobRef> pets = new ArrayList<>();
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (entity instanceof MobRef pet && PETS.contains(pet.type()) && player.uuid().equals(pet.tameOwner())
          && !pet.uuid().equals(target.uuid()) && !pet.isDead()) {
        pets.add(pet);
      }
    }
    if (pets.isEmpty()) {
      return Outcome.MISSED;
    }
    pets.sort(Comparator.comparingDouble((MobRef pet) -> pet.location().distanceSquared(player.location())));
    int count = Math.min(pets.size(), byLevel(getConfig().petsByLevel, use.level()));
    long until = AdaptApi.clock().tick() + byLevel(getConfig().chaseTicksByLevel, use.level());
    double bonus = byLevel(getConfig().bonusDamageByLevel, use.level());
    if (marks.size() > MARK_LIMIT) {
      long now = AdaptApi.clock().tick();
      marks.values().removeIf((Mark mark) -> mark.untilTick() < now);
    }
    int chase = byLevel(getConfig().chaseTicksByLevel, use.level());
    RangedFidelity.outline(player, "marking", target, new Rgb(120, 200, 255), chase);
    for (MobRef pet : pets.subList(0, count)) {
      ArrowShots.layer(pet, RangedFidelity.LAYER_PET_INTENT, 0, chase);
      marks.put(pet.uuid(), new Mark(target.uuid(), until, bonus));
      AdaptApi.scheduler().runEntity(pet, () -> pet.setTarget(target));
    }
    cue(target, FxCue.of(RangedPairCues.MARKING_SHOT), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.ANGRY_VILLAGER, 4, 0.4D));
    return Outcome.INSTANT;
  }

  private record Mark(UUID target, long untilTick, double bonus) {
  }

  @ConfigDescription("An arrow hit marks its target and your nearby pets chase it with extra attack damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Pets sent after the mark at levels 1, 2 and 3.", impact = "Higher values send more of the pack.")
    int[] petsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks the pets chase with the bonus at levels 1, 2 and 3.", impact = "Higher values keep the chase going longer.")
    int[] chaseTicksByLevel = {80, 120, 160};
    @ConfigDoc(value = "Extra damage each bite on the mark deals at levels 1, 2 and 3.", impact = "Higher values make the chasing pets hit harder.")
    double[] bonusDamageByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Blocks from you within which pets answer the mark.", impact = "Higher values call pets from farther away.")
    double petReach = 16D;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
