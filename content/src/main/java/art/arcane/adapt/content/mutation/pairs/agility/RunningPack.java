package art.arcane.adapt.content.mutation.pairs.agility;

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
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Taming, second ability: while you sprint well into Slipstream's run, your pets nearby run at your
 * pace with Speed, so they keep up through a long run instead of falling behind.
 */
public final class RunningPack extends PairAbility<RunningPack.Config> {
  private static final Id CUE_PACK = Id.adapt("agility/running_pack");
  private static final int CUES_PER_RUN = 3;
  private static final Id SPEED = Id.minecraft("speed");
  private final Map<UUID, Long> retortAt = playerState();
  private final Map<UUID, Long> pacedAt = playerState();
  private final Map<UUID, Set<UUID>> runPack = playerState();

  public RunningPack(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_horse_armor"));
    requires(Slipstream.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().speedAmplifierByLevel, level) + 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().startShareByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 3);
  }

  @Override
  public void unregister() {
    PackPounce.clear(this);
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PackPounce.bite(this, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void defend(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.finalDamage() <= 0D || !(e.entity() instanceof PlayerRef player)
        || !(e.damager() instanceof MobRef attacker)
        || !(player.isSprinting() || AgilityMoves.sliding(player) || !player.isOnGround())) {
      return;
    }
    int level = getActiveLevel(player);
    long tick = AgilityMoves.now();
    if (level <= 0 || retortAt.getOrDefault(player.uuid(), Long.MIN_VALUE) > tick) {
      return;
    }
    Alpha alpha = owned(Alpha.ID, Alpha.class);
    double range = alpha != null && alpha.getActiveLevel(player) > 0 ? alpha.getAuraRadius(alpha.getActiveLevel(player))
        : byLevel(getConfig().retortRadius, level);
    if (PackPounce.send(this, player, attacker, range, byLevel(getConfig().bonusByLevel, level))) {
      retortAt.put(player.uuid(), tick + byLevel(getConfig().retortTicks, level));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    long now = AgilityMoves.now();
    if (!player.isSprinting()) {
      runPack.remove(player.uuid());
      return;
    }
    if (now - pacedAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) < getConfig().paceTicks) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || AgilityMoves.runProgress(player) < byLevel(getConfig().startShareByLevel, level)) {
      return;
    }
    pacedAt.put(player.uuid(), now);
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double radius = getConfig().radius;
    int paced = 0;
    for (EntityRef nearby : player.nearbyEntities(radius, radius / 2D, radius)) {
      if (nearby instanceof LivingRef pet && nearby.has(EntityTrait.TAMEABLE) && player.uuid().equals(nearby.tameOwner())) {
        pet.addEffect(EffectInstance.of(SPEED, (int) getConfig().paceTicks * 2,
            byLevel(getConfig().speedAmplifierByLevel, use.level())).withParticles(false));
        paced++;
        fallIn(player, pet);
      }
    }
    return paced > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** A pet falling in for the first time this run kicks dust; a refresh is silent, and only the first few show. */
  private void fallIn(PlayerRef player, LivingRef pet) {
    Set<UUID> pack = runPack.computeIfAbsent(player.uuid(), (UUID missing) -> new HashSet<>());
    if (pack.size() >= CUES_PER_RUN || !pack.add(pet.uuid())) {
      return;
    }
    boolean voice = pack.size() == 1;
    BlockStateRef floor = pet.world().blockAt(pet.location()).relative(BlockFace.DOWN).state();
    cue(pet, new FxCue(CUE_PACK, AgilityMoves.args(this).id("floor", floor.type()).id("pet", pet.type())
        .number("height", pet.height()).number("width", pet.width()).flag("voice", voice).build()), FxPriority.TRAIL,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.blockCrack(floor), 3, 0D, 0.05D, 0D, 0.15D, 0.05D));
  }

  @ConfigDescription("Sprinting well into the run gives your nearby pets Speed to keep pace.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Speed amplifier given to pets at levels 1, 2 and 3, 0 for Speed I.", impact = "Higher values let pets run faster.")
    int[] speedAmplifierByLevel = {0, 0, 1};
    @ConfigDoc(value = "Share of Slipstream's top run speed reached before pets keep pace, at levels 1, 2 and 3.", impact = "Lower values bring the pack along sooner.")
    double[] startShareByLevel = {0.7D, 0.5D, 0.3D};
    @ConfigDoc(value = "Radius in which pets keep pace, in blocks.", impact = "Higher values reach pets further behind.")
    double radius = 16D;
    @ConfigDoc(value = "Ticks between pace refreshes.", impact = "Lower values follow your run closer but cost more.")
    long paceTicks = 20L;
    @ConfigDoc(value = "Bonus to each pet's first bite at each level.", impact = "Higher values strengthen the counterattack.")
    double[] bonusByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Distance to call pets without Alpha at each level.", impact = "Higher values reach farther.")
    double[] retortRadius = {14D, 18D, 22D};
    @ConfigDoc(value = "Ticks between pack counters at each level.", impact = "Higher values space attacks farther apart.")
    long[] retortTicks = {120L, 100L, 80L};
  }
}
