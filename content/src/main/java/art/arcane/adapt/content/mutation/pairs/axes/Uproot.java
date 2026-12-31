package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Axes leading Excavation, second ability: the axe hit that brings a creature standing on soft ground to your full
 * Sunder shred sinks it half into the earth. It cannot move or jump for a moment and takes more from your axe while
 * sunk; players are only slowed.
 */
public final class Uproot extends PairAbility<Uproot.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final long TICK_MILLIS = 50L;
  private final Map<UUID, Long> readyAt = playerState();
  private final Map<UUID, Sunk> sunk = playerState();

  public Uproot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rooted_dirt"));
    requires(SunderingCleave.ID);
    AxesKit.onShred(this, this::shredded);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(Math.round(byLevel(getConfig().holdSecondsByLevel, level) * 1000D), 1), 1);
  }

  @Override
  public void unregister() {
    readyAt.clear();
    sunk.clear();
    super.unregister();
  }

  private void shredded(PlayerRef attacker, LivingRef target, int before, int after, int cap, double armorRemoved) {
    if (cap <= 0 || before >= cap || after < cap || getActiveLevel(attacker) <= 0 || !target.isOnGround()
        || !target.isValid() || target.isDead()) {
      return;
    }
    BlockRef ground = target.world().blockAt(target.location().add(0D, -0.5D, 0D));
    if (!ExcavationBlocks.isShovelable(ground.type()) || !ready(target)) {
      return;
    }
    fire(attacker, target, target.location(), Mutations.farmed(attacker, target), ground.type());
  }

  private boolean ready(LivingRef target) {
    Long next = readyAt.get(target.uuid());
    return next == null || AdaptApi.clock().millis() >= next;
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    Id block = context(Id.class);
    PlayerRef player = use.player();
    if (target == null || block == null || !TargetRules.harmable(this, player, target)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    Config config = getConfig();
    boolean mob = !(target instanceof PlayerRef);
    int ticks = (int) Math.max(1L, Math.round((mob ? byLevel(config.holdSecondsByLevel, level) : config.playerSlowSeconds) * 20D));
    if (mob && (TargetRules.isBoss(target) || !Roots.apply(this, target, ticks, player, 0D))) {
      return Outcome.MISSED;
    }
    target.addEffect(EffectInstance.of(SLOWNESS, ticks, mob ? config.slowAmplifier : config.playerSlowAmplifier));
    readyAt.put(target.uuid(), AdaptApi.clock().millis() + config.perTargetMillis);
    if (mob) {
      sink(player, target, ticks);
    }
    cue(target.location(), new FxCue(AxesDeclarations.CUE_UPROOT, FxArgs.builder().id("block", block)
        .number("width", target.width()).integer("ticks", ticks).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .ring(Particles.blockCrack(target.world().blockAt(target.location().add(0D, -0.5D, 0D)).state()),
                Math.max(0.6D, target.width()), 12, 0.1D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.9F, 0.7F));
    return Outcome.QUIET;
  }

  /** Drops the mob into its own column and brings it back up when the hold ends. */
  private void sink(PlayerRef owner, LivingRef target, int ticks) {
    double depth = Math.min(getConfig().sinkBlocks, target.height() * getConfig().sinkShare);
    Loc above = target.location();
    target.teleport(above.add(0D, -depth, 0D), TeleportCause.PLUGIN);
    Sunk entry = new Sunk(owner.uuid(), AdaptApi.clock().millis() + ticks * TICK_MILLIS);
    sunk.put(target.uuid(), entry);
    Runnable release = () -> {
      if (sunk.remove(target.uuid(), entry) && target.isValid() && !target.isDead()) {
        target.teleport(target.location().add(0D, depth, 0D), TeleportCause.PLUGIN);
      }
    };
    AdaptApi.scheduler().runEntity(target, release, ticks, () -> sunk.remove(target.uuid(), entry));
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null) {
      return;
    }
    Sunk held = sunk.get(hit.target().uuid());
    if (held != null && held.owner().equals(hit.attacker().uuid()) && held.until() > AdaptApi.clock().millis()) {
      e.setDamage(e.damage() * (1D + getConfig().damageBonus));
    }
  }

  private record Sunk(UUID owner, long until) {
  }

  @ConfigDescription("An axe hit that fully shreds a creature on soft ground sinks it into the earth, holding it and leaving it open.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds a mob stays sunk at levels 1, 2 and 3.", impact = "Higher values hold mobs longer.")
    double[] holdSecondsByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Extra axe damage a sunk mob takes.", impact = "Higher values reward hitting sunk mobs more.")
    double damageBonus = 0.2D;
    @ConfigDoc(value = "Milliseconds before the same creature can be sunk again.", impact = "Higher values space the pins out.")
    long perTargetMillis = 6_000L;
    @ConfigDoc(value = "Slowness amplifier on a sunk mob.", impact = "Higher values slow it harder; 6 is Slowness VII.")
    int slowAmplifier = 6;
    @ConfigDoc(value = "Seconds a struck player is slowed instead of sunk.", impact = "Higher values slow players longer.")
    double playerSlowSeconds = 1D;
    @ConfigDoc(value = "Slowness amplifier on a struck player.", impact = "Higher values slow players harder; 2 is Slowness III.")
    int playerSlowAmplifier = 2;
    @ConfigDoc(value = "Blocks a mob sinks into the ground.", impact = "Higher values sink tall mobs deeper.")
    double sinkBlocks = 0.4D;
    @ConfigDoc(value = "Largest share of a mob's height it may sink.", impact = "Higher values let small mobs sink deeper.")
    double sinkShare = 0.4D;
  }
}
