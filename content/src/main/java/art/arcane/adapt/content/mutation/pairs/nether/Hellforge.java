package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeLeech;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Optional;
import java.util.Set;

/**
 * Nether leading Golemancy, first ability: your golems are forged for hell. Fire, lava and magma cannot hurt them,
 * explosions and fireballs hurt them less, and they keep up with you across lava: a following golem that cannot reach
 * you is moved beside you once a second, and one in lava floats.
 */
public final class Hellforge extends PairAbility<Hellforge.Config> {
  private static final Set<Id> BLAST_TYPES = Set.of(Id.minecraft("fireball"), Id.minecraft("unattributed_fireball"),
      Id.minecraft("explosion"), Id.minecraft("player_explosion"));
  private static final int LAYER_TICKS = 40;

  private final GolemOwnerTicks ticks;

  public Hellforge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
    ticks = new GolemOwnerTicks(() -> getConfig().floatTicks, this::tick);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().blastWardByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().followRange, 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level > 0) {
      ticks.start(player);
    } else {
      ticks.stop(player);
    }
  }

  @Override
  public void unregister() {
    ticks.stopAll();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      ticks.start(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    ticks.stop(e.player());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.entity() instanceof PlayerRef || !(NetherBlazeLeech.isFireDamage(e) || blast(e))) {
      return;
    }
    PlayerRef owner = NetherKit.golemOwner(e.entity());
    if (owner != null && getActiveLevel(owner) > 0) {
      fire(owner, null, e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent hit = context(EntityDamageEvent.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    EntityRef golem = hit.entity();
    if (NetherBlazeLeech.isFireDamage(hit)) {
      hit.setCancelled(true);
      golem.setFireTicks(0);
      return Outcome.QUIET;
    }
    hit.setDamage(hit.damage() * (1D - byLevel(getConfig().blastWardByLevel, use.level())));
    cue(golem.location().add(0D, 1D, 0D), new FxCue(NetherDeclarations.Cues.HELLFORGE, FxArgs.builder()
            .flag("ward", true).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) ->
            fallback.burst(Particles.SMALL_FLAME, 6, 0.4D)
                .sound(Id.minecraft("entity.iron_golem.damage"), 0.5F, 0.6F));
    return Outcome.QUIET;
  }

  private static boolean blast(EntityDamageEvent e) {
    return e.cause() == DamageCause.ENTITY_EXPLOSION || e.cause() == DamageCause.BLOCK_EXPLOSION
        || BLAST_TYPES.contains(e.damageType());
  }

  private void tick(PlayerRef owner, long run) {
    int level = getActiveLevel(owner);
    if (level <= 0 || !owner.isOnline()) {
      ticks.stop(owner);
      return;
    }
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return;
    }
    Config c = getConfig();
    boolean follow = run % Math.max(1L, c.followGapTicks / Math.max(1L, c.floatTicks)) == 0L;
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      MobRef golem = handle.entity();
      if (handle.isRetired() || golem == null || !golem.isValid() || golem.isDead()
          || !NetherKit.within(owner, golem, c.followRange)) {
        continue;
      }
      boolean swimming = golem.isInLava();
      boolean away = !NetherKit.within(owner, golem, c.reach);
      boolean ownerInLava = owner.isInLava() && !NetherKit.within(owner, golem, c.landRadius);
      if (swimming || (follow && (away || ownerInLava))) {
        boolean moved = NetherKit.lavaFollow(this, owner, golem, c.landRadius);
        if (moved || (swimming && follow)) {
          show(owner, golem, golem.isInLava());
        }
      }
      if (follow) {
        NetherKit.layer(golem, NetherDeclarations.Layers.HELLFORGE, 1, LAYER_TICKS);
      }
    }
  }

  private void show(PlayerRef owner, MobRef golem, boolean lava) {
    cue(golem.location(), new FxCue(NetherDeclarations.Cues.HELLFORGE, FxArgs.builder().flag("lava", lava).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(SkillMaterial.NETHER_EMBER, 0.7F), 4, 0D, 0.3D, 0D, 0.3D, 0D)
            .particle(Particles.SMALL_FLAME, 2, 0D, 0.2D, 0D, 0.2D, 0.01D)
            .sound(Id.minecraft("entity.iron_golem.step"), 0.5F, 0.5F));
  }

  @ConfigDescription("Your golems take no fire, lava or magma damage, follow you across lava and take less blast damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of explosion and fireball damage your golems ignore, at levels 1, 2 and 3.", impact = "Higher values make golems sturdier against ghasts and creepers.")
    double[] blastWardByLevel = {0.5D, 0.65D, 0.8D};
    @ConfigDoc(value = "How far from you, in blocks, a golem is still brought along.", impact = "Higher values rescue golems from further away.")
    double followRange = 32D;
    @ConfigDoc(value = "Ticks between the times a golem that cannot reach you is moved to you.", impact = "Lower values catch golems up sooner.")
    int followGapTicks = 20;
    @ConfigDoc(value = "Ticks between checks that keep a golem in lava afloat.", impact = "Lower values keep golems higher but cost more.")
    int floatTicks = 5;
    @ConfigDoc(value = "Distance in blocks past which a following golem counts as left behind.", impact = "Lower values bring golems closer more often.")
    double reach = 6D;
    @ConfigDoc(value = "How close to you, in blocks, a moved golem lands.", impact = "Higher values let golems land further from you.")
    double landRadius = 3D;
  }
}
