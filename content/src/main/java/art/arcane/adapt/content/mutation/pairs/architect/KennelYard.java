package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.TameRegeneration;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PlayerPlacements;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.AnimalOps;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Taming, second ability: pets sitting near a bed you placed heal over time while you are away from
 * it, and stand up with Pack Leader Aura's Speed.
 */
public final class KennelYard extends PairAbility<KennelYard.Config> {
  private static final Id SPEED = Id.minecraft("speed");
  private static final String CHANNEL = "architect/kennel_yard";
  private static final Rgb HOME = Rgb.of(0xF3C98B);
  private static final int RING_TICKS = 30;
  private static final int MOST_BEDS = 4;
  private final PlayerPlacements beds = new PlayerPlacements("kennel-yard-beds", MOST_BEDS);
  private final Map<UUID, Set<UUID>> resting = new ConcurrentHashMap<>();
  private final Map<UUID, Long> healedAt = playerState();

  public KennelYard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("red_bed"));
    setInterval(1000);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().healByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().speedMillisByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (isBed(e.block()) && getActiveLevel(e.player()) > 0) {
      beds.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    beds.forget(e.player().uuid());
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (PlayerProfile data : learnedCandidates(now)) {
      PlayerRef player = data.player();
      if (player != null && getActiveLevel(player) > 0) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    AnimalOps animals = AdaptApi.platform().host().animals();
    Set<UUID> before = resting.getOrDefault(owner.uuid(), Set.of());
    Set<UUID> now = new HashSet<>();
    long time = System.currentTimeMillis();
    boolean healRound = time - healedAt.getOrDefault(owner.uuid(), 0L) >= getConfig().healEveryMillis;
    if (healRound) {
      healedAt.put(owner.uuid(), time);
    }
    boolean acted = false;
    for (BlockRef bed : beds.standing(owner, KennelYard::isBed)) {
      double radius = getConfig().radius;
      boolean ringed = false;
      boolean away = !bed.world().equals(owner.world()) || owner.location().distanceSquared(bed.center())
          > getConfig().awayDistance * getConfig().awayDistance;
      List<EntityRef> near = bed.world().entitiesIn(Box.around(bed.center().position(),
          radius, radius, radius), (EntityRef entity) -> TamePets.isOwnedPet(entity, owner.uuid()));
      for (EntityRef entity : near) {
        if (!(entity instanceof LivingRef pet)) {
          continue;
        }
        if (animals.isSitting(pet)) {
          now.add(pet.uuid());
          if (!ringed) {
            ringed = ArchitectMarks.ring(owner, CHANNEL, ArchitectMarks.key(bed), bed.center().add(0D, -0.45D, 0D),
                radius, 32, HOME, RING_TICKS);
          }
          if (away && healRound && pet.health() < pet.maxHealth()) {
            double amount = byLevel(getConfig().healByLevel, use.level());
            AdaptApi.scheduler().runEntity(pet, () -> TameRegeneration.heal(this, owner, pet, amount));
            acted = true;
          }
        } else if (before.contains(pet.uuid())) {
          pet.addEffect(EffectInstance.of(SPEED, (int) (byLevel(getConfig().speedMillisByLevel, use.level()) / 50L), 0));
          cue(pet.location(), FxCue.of(ArchitectDeclarations.Cues.KENNEL_REST), FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback.burst(Particles.HAPPY_VILLAGER, 4, 0.4D));
          acted = true;
        }
      }
    }
    if (now.isEmpty()) {
      if (resting.remove(owner.uuid()) != null && ArchitectMarks.renders(owner)) {
        MarkPort.current().clearViewer(CHANNEL, owner.uuid());
      }
    } else {
      resting.put(owner.uuid(), now);
    }
    return acted ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static boolean isBed(BlockRef block) {
    return block.type().path().endsWith("_bed");
  }

  @ConfigDescription("Pets sitting by a bed you placed heal while you are away and stand up with Speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health each resting pet regains per round at levels 1, 2 and 3.", impact = "Higher values heal pets faster.")
    double[] healByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Speed a pet gets on standing up at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the pet fast longer.")
    long[] speedMillisByLevel = {10_000L, 20_000L, 30_000L};
    @ConfigDoc(value = "Time between healing rounds, in milliseconds.", impact = "Lower values heal more often.")
    long healEveryMillis = 5_000L;
    @ConfigDoc(value = "Blocks around the bed a pet may sit.", impact = "Higher values make a wider yard.")
    double radius = 6D;
    @ConfigDoc(value = "Blocks from the bed you must be for it to count as away.", impact = "Lower values heal pets while you are nearer.")
    double awayDistance = 24D;
  }
}
