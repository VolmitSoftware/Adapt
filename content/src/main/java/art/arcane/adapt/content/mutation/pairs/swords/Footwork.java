package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.client.AdaptClientApi;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.agility.AgilityWindUp;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.sword.KernelGrants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Swords leading Agility, second ability: sword hits while sprinting keep the sprint and the speed built up, and each one
 * adds Armor-Up plating that holds while the run goes on. At the top level the running hit throws the target twice as far.
 */
public final class Footwork extends PairAbility<Footwork.Config> {
  private final KernelGrants grants;
  private final Map<UUID, Vec3> runs = playerState();
  private final Map<UUID, Long> plated = playerState();
  private final Map<UUID, Shove> shoves = playerState();

  public Footwork(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
    grants = new KernelGrants(SwordsDeclarations.KERNEL_FOOTWORK, (PlayerRef player) -> {
      int level = getActiveLevel(player);
      return level > 0 && AdaptClientApi.renders(player, ClientFeature.MOTION) ? MotionTuning.ofLevel(level) : null;
    }).armedWhile((PlayerRef player) -> SwordsKit.isSword(player.inventory().mainHand()));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().platingByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().capBonusByLevel, level), 0), 2);
    statLore(v, onOff(level >= getConfig().knockbackLevel), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    grants.sync(player);
  }

  @Override
  public void unregister() {
    grants.close();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    grants.sync(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    rearm(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    rearm(e.player());
  }

  /** The held item changes after these events, so the kernel is armed again on the next tick. */
  private void rearm(PlayerRef player) {
    if (grants.granted(player)) {
      AdaptApi.scheduler().runEntity(player, () -> grants.arm(player), 1L);
    }
  }

  /** Records the run the hit is about to cut, before vanilla stops the sprint. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef attacker && attacker.isSprinting() && getActiveLevel(attacker) > 0
        && SwordsKit.isSword(attacker.inventory().mainHand())) {
      runs.put(attacker.uuid(), attacker.movement().withY(0D));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef attacker) || runs.isEmpty()) {
      return;
    }
    Vec3 run = runs.remove(attacker.uuid());
    if (run == null || e.isCancelled() || resolveMeleeContext(e, ItemKinds::isSword) == null
        || !(e.entity() instanceof LivingRef target) || (target instanceof PlayerRef blocker && blocker.isBlocking())) {
      return;
    }
    fire(attacker, target, target.location(), false, new Hit(target, run));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    if (shoves.isEmpty() || !(e.attacker() instanceof PlayerRef attacker)) {
      return;
    }
    Shove shove = shoves.get(attacker.uuid());
    if (shove != null && shove.tick() == AdaptApi.clock().tick() && shove.target().equals(e.entity().uuid())) {
      shoves.remove(attacker.uuid());
      Vec3 push = e.knockback();
      double scale = getConfig().knockbackMultiplier;
      e.setKnockback(new Vec3(push.x() * scale, push.y(), push.z() * scale));
    }
  }

  /** Plating holds while the run goes on and drains as usual once it stops. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (plated.isEmpty()) {
      return;
    }
    PlayerRef player = e.player();
    if (!plated.containsKey(player.uuid())) {
      return;
    }
    if (!player.isSprinting()) {
      plated.remove(player.uuid());
      return;
    }
    holdDrain(player);
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    keepRun(player, hit.run());
    double added = plate(player, level);
    if (level >= getConfig().knockbackLevel) {
      shoves.put(player.uuid(), new Shove(hit.target().uuid(), AdaptApi.clock().tick()));
    }
    show(player, hit.run(), added > 0D);
    return Outcome.QUIET;
  }

  /**
   * Keeps the sprint and the built-up speed. An Adapt client skips vanilla's sprint stop and speed cut itself; the
   * server's sprint flag comes back the next tick, and a vanilla client is pushed back to its run speed.
   */
  private void keepRun(PlayerRef player, Vec3 run) {
    long until = System.currentTimeMillis() + getConfig().holdRunMillis;
    Slipstream slipstream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    if (slipstream != null) {
      slipstream.holdRun(player.uuid(), until);
    }
    AgilityWindUp windUp = PairAbility.owned(AgilityWindUp.ID, AgilityWindUp.class);
    if (windUp != null) {
      windUp.holdRun(player.uuid(), until);
    }
    boolean predicted = grants.granted(player) && AdaptClientApi.renders(player, ClientFeature.MOTION);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isOnline() || player.isDead() || player.vehicle() != null) {
        return;
      }
      player.setSprinting(true);
      if (!predicted && run.lengthSquared() > 0D) {
        player.setVelocity(new Vec3(run.x(), player.velocity().y(), run.z()));
      }
    }, 1L);
  }

  /** Adds the level's plating up to Armor-Up's cap plus the level's bonus; the armor added, 0 without Armor-Up. */
  private double plate(PlayerRef player, int level) {
    AgilityArmorUp armorUp = armorUp();
    if (armorUp == null) {
      return 0D;
    }
    double added = armorUp.add(player, byLevel(getConfig().platingByLevel, level), byLevel(getConfig().capBonusByLevel, level));
    plated.put(player.uuid(), System.currentTimeMillis());
    holdDrain(player);
    return added;
  }

  private void holdDrain(PlayerRef player) {
    AgilityArmorUp armorUp = armorUp();
    if (armorUp != null) {
      armorUp.holdDrain(player.uuid(), System.currentTimeMillis() + getConfig().drainHoldMillis);
    }
  }

  private static @Nullable AgilityArmorUp armorUp() {
    AgilityArmorUp armorUp = PairAbility.owned(AgilityArmorUp.ID, AgilityArmorUp.class);
    return armorUp == null || !armorUp.isEnabled() ? null : armorUp;
  }

  private void show(PlayerRef player, Vec3 run, boolean plating) {
    Loc feet = player.location();
    Vec3 direction = run.lengthSquared() > 1.0E-6D ? run.normalize() : player.location().direction().withY(0D);
    cue(feet, new FxCue(SwordsDeclarations.CUE_FOOTWORK, FxArgs.builder().vector("direction", direction)
            .flag("plating", plating).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.particle(Particles.dust(SkillMaterial.AGILITY_LEATHER, 0.8F), 5, -direction.x() * 0.3D, 0.05D,
              -direction.z() * 0.3D, 0.15D, 0D);
          if (plating) {
            fx.particle(Particles.dust(SkillMaterial.SWORDS_STEEL, 0.6F), 3, 0D, 1.1D, 0D, 0.2D, 0D);
          }
          fx.chord(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.4F, 1.2F, Sounds.ITEM_ARMOR_EQUIP_IRON, 0.3F, 1.3F);
        });
    SwordsPack.card(this, feet.add(0D, 0.1D, 0D), player, PackLook.GUST_RING, SkillMaterial.AGILITY_LEATHER, 0.8D, 4);
  }

  /** The sprinting hit {@link #run} answers: its target and the run speed recorded before it. */
  private record Hit(LivingRef target, Vec3 run) {
  }

  /** The target whose knockback this tick is doubled. */
  private record Shove(UUID target, long tick) {
  }

  @ConfigDescription("Sword hits while sprinting keep your sprint and speed and add Armor-Up plating.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor-Up plating each sprinting sword hit adds at levels 1, 2 and 3, in armor points.", impact = "Higher values plate you faster.")
    double[] platingByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Armor points the plating may go above Armor-Up's own cap at levels 1, 2 and 3.", impact = "Higher values let running hits stack more armor.")
    double[] capBonusByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Lowest level at which a sprinting hit throws the target farther.", impact = "Lower values bring the stronger shove earlier.")
    int knockbackLevel = 3;
    @ConfigDoc(value = "Horizontal knockback multiplier of a sprinting hit from that level.", impact = "Higher values throw targets farther.")
    double knockbackMultiplier = 2D;
    @ConfigDoc(value = "Milliseconds Slipstream and Wind Up keep their run bonus through the sprint stop a hit causes.", impact = "Higher values forgive longer gaps after a hit.")
    long holdRunMillis = 500L;
    @ConfigDoc(value = "Milliseconds plating stops draining after each sprinting hit or step.", impact = "Higher values keep plating a little after the run stops.")
    long drainHoldMillis = 400L;
  }
}
