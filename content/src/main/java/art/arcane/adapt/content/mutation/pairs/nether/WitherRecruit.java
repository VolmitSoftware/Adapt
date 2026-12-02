package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.MinionKind;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.service.ServiceRegistration;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Nether leading Golemancy, third ability: a wither skeleton you kill can rise again as your servant for a minute,
 * sword and all, as Bone Frame raises servants. One recruit at a time.
 */
public final class WitherRecruit extends PairAbility<WitherRecruit.Config> {
  static final Id WITHER_SKELETON = Id.minecraft("wither_skeleton");
  private final Map<UUID, MobRef> recruits = new ConcurrentHashMap<>();
  private final Map<UUID, UUID> masters = new ConcurrentHashMap<>();
  private final ServiceRegistration minionKind = Minions.register(new MinionKind() {
    @Override
    public boolean matches(EntityRef entity) {
      return masters.containsKey(entity.uuid());
    }

    @Override
    public @Nullable UUID ownerOf(EntityRef entity) {
      return masters.get(entity.uuid());
    }
  });

  public WitherRecruit(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().servantTicks * 50L, 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  /** The recruit serving the player now, or null. */
  @Nullable MobRef recruit(PlayerRef player) {
    MobRef recruit = recruits.get(player.uuid());
    return recruit == null || !recruit.isValid() || recruit.isDead() ? null : recruit;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    if (masters.containsKey(victim.uuid())) {
      e.drops().clear();
      e.setDroppedExp(0);
      return;
    }
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || !WITHER_SKELETON.equals(victim.type()) || getActiveLevel(killer) <= 0
        || recruit(killer) != null) {
      return;
    }
    fire(killer, victim, victim.location(), Mutations.farmed(killer, victim), e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    UUID master = masters.isEmpty() ? null : masters.get(e.entity().uuid());
    if (master != null && e.target() != null && (e.target().uuid().equals(master) || e.target() instanceof PlayerRef)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (recruits.isEmpty() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || masters.containsKey(target.uuid())) {
      return;
    }
    MobRef recruit = recruit(player);
    if (recruit != null && !(target instanceof PlayerRef)) {
      recruit.setTarget(target);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    MobRef recruit = recruits.remove(e.player().uuid());
    if (recruit != null) {
      dismiss(recruit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc at = e.entity().location();
    EntityRef spawned = at.world().spawn(WITHER_SKELETON, at, (EntityRef entity) -> {
      if (entity instanceof MobRef mob) {
        mob.setEquipment(EquipmentSlot.MAIN_HAND, NetherKit.item(Id.minecraft("stone_sword"), 1));
        mob.setEquipmentDropChance(EquipmentSlot.MAIN_HAND, 0F);
        mob.setPersistent(false);
        mob.setRemoveWhenFarAway(true);
      }
    });
    if (!(spawned instanceof MobRef recruit)) {
      if (spawned != null) {
        spawned.remove();
      }
      return Outcome.MISSED;
    }
    enlist(player, recruit);
    cue(at.add(0D, 1D, 0D), FxCue.of(NetherDeclarations.Cues.RECRUIT_RISE), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .column(Particles.SOUL, 12, 2D)
            .sound(Sounds.ENTITY_WITHER_SKELETON_HURT, 0.7F, 0.6F));
    return Outcome.lasting(recruit, getConfig().servantTicks);
  }

  /** Binds a freshly risen recruit to the player; it counts as the player's minion until dismissed. */
  void enlist(PlayerRef player, MobRef recruit) {
    recruits.put(player.uuid(), recruit);
    NetherKit.layer(recruit, NetherDeclarations.Layers.SOUL_BOUND, 0, 0);
    masters.put(recruit.uuid(), player.uuid());
    AdaptApi.scheduler().runEntity(recruit, () -> {
      if (recruits.remove(player.uuid(), recruit)) {
        dismiss(recruit);
      }
    }, getConfig().servantTicks);
  }

  @Override
  public void unregister() {
    super.unregister();
    minionKind.withdraw();
  }

  private void dismiss(MobRef recruit) {
    masters.remove(recruit.uuid());
    if (recruit.isValid()) {
      cue(recruit.location().add(0D, 1D, 0D), FxCue.of(NetherDeclarations.Cues.RECRUIT_FADE), FxPriority.TRANSITION,
          FxKind.AESTHETIC, null, (FxEmitter fallback) -> fallback.burst(Particles.SOUL, 10, 0.4D));
      recruit.remove();
    }
  }

  @ConfigDescription("Wither skeletons you kill can rise as your servant for a minute.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a wither skeleton you kill rises for you, at levels 1, 2 and 3.", impact = "Higher values recruit more often.")
    double[] chanceByLevel = {0.10D, 1D / 7D, 0.20D};
    @ConfigDoc(value = "How long a recruit serves, in ticks.", impact = "Higher values keep it longer.")
    int servantTicks = 1200;
  }
}
