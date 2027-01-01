package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.WeaponStrike;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;

/**
 * Swords leading Axes, second ability: sneak and left-click air at a creature out of reach to throw your sword. It
 * spins out as a display, cuts the creature with a full sword hit carrying every sword effect, and returns. The sword
 * never leaves the inventory.
 */
public final class FlyingEdge extends PairAbility<FlyingEdge.Config> {
  public FlyingEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("trident"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rangeByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().multiplierByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 1), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Runs before Machete's swing so a throw is never also a cut at the leaves. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.LEFT_CLICK_AIR || e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || !SwordsKit.isSword(e.item()) || player.hasCooldown(e.item().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef target = aimed(player, byLevel(getConfig().rangeByLevel, getActiveLevel(player)));
    if (target != null && fire(player, target, target.location(), false, new Throw(e.item().copy()))) {
      e.setCancelled(true);
    }
  }

  /** The first creature along the player's look between the minimum range and {@code range}, or null. */
  private LivingRef aimed(PlayerRef player, double range) {
    Vec3 eye = player.eyeLocation().position();
    RayHit hit = player.world().rayTrace(eye, player.location().direction(), range, false, getConfig().raySize,
        (EntityRef candidate) -> candidate instanceof LivingRef living && !living.uuid().equals(player.uuid())
            && !living.isDead());
    if (hit == null || !(hit.entity() instanceof LivingRef living)
        || hit.position().distanceSquared(eye) < getConfig().minRange * getConfig().minRange
        || !canDamageTarget(player, living) || isProtectedFriendly(player, living)) {
      return null;
    }
    return living;
  }

  @Override
  public Outcome run(BlockUse use) {
    Throw thrown = context(Throw.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    if (thrown == null || target == null || !SwordsKit.isSword(player.inventory().mainHand())) {
      return Outcome.MISSED;
    }
    int level = use.level();
    Config config = getConfig();
    ItemRef sword = thrown.sword();
    wear(player);
    int cooldownTicks = (int) Math.max(1L, cooldownMillis(level) / 50L);
    player.setCooldown(sword.type(), cooldownTicks);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    double distance = player.eyeLocation().position().distance(target.location().position());
    long flightTicks = (long) Math.ceil(distance / config.flightSpeed) + 1L;
    AxeThrow.displayFlight(this, player, sword, target, config.flightSpeed, (LivingRef struck) -> strike(player, struck, sword, level));
    launchFx(player, target);
    AdaptApi.scheduler().runEntity(player, () -> returnFx(player), flightTicks * 2L);
    return Outcome.QUIET;
  }

  private void strike(PlayerRef player, LivingRef struck, ItemRef sword, int level) {
    if (!player.isOnline() || player.isDead() || struck.isDead() || !canDamageTarget(player, struck)
        || isProtectedFriendly(player, struck)) {
      return;
    }
    Loc contact = FxAnchors.contact(struck, player.location());
    if (PassingCut.shielded(player, struck)) {
      cue(contact, new FxCue(SwordsDeclarations.CUE_FLYING_EDGE, FxArgs.builder().flag("blocked", true).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 1.0F));
      return;
    }
    double share = byLevel(getConfig().multiplierByLevel, level);
    double before = struck.health();
    if (!WeaponStrike.strike(this, player, struck, sword, share, share, Vec3.ZERO)) {
      return;
    }
    SwordsKit.applyOnHit(player, struck, sword, Math.max(0D, before - struck.health()), false);
    AxesKit.addSunder(player, struck, getConfig().shredStacks);
    cue(contact, new FxCue(SwordsDeclarations.CUE_FLYING_EDGE, FxArgs.builder().flag("hit", true)
            .vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .burst(Particles.CRIT, 6, 0.2D)
            .particle(Particles.dust(SkillMaterial.SWORDS_STEEL, 0.6F), 3, 0.2D, 0.2D, 0.2D, 0.05D, 0D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.8F, 1.0F));
  }

  /** Two durability off the thrown sword; it is never broken by a throw, so it stops at one point left. */
  private void wear(PlayerRef player) {
    ItemRef held = player.inventory().mainHand();
    if (held.isUnbreakable() || held.maxDamage() <= 0) {
      return;
    }
    ItemRef worn = held.copy();
    worn.setDamage(Math.min(held.maxDamage() - 1, held.damage() + getConfig().durabilityCost));
    player.inventory().setMainHand(worn);
  }

  private void launchFx(PlayerRef player, LivingRef target) {
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    Vec3 to = FxAnchors.contact(target, player.location()).position();
    Vec3 along = to.subtract(hand.position());
    cue(hand, new FxCue(SwordsDeclarations.CUE_FLYING_EDGE, FxArgs.builder().vector("to", to).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .line(Particles.dust(SkillMaterial.SWORDS_STEEL, 0.5F), along.x(), along.y(), along.z(), getConfig().trailPoints)
            .sound(Sounds.ITEM_TRIDENT_THROW, 0.7F, 1.2F));
  }

  private void returnFx(PlayerRef player) {
    if (!player.isOnline() || player.isDead()) {
      return;
    }
    cue(FxAnchors.hand(player, Hand.MAIN_HAND), new FxCue(SwordsDeclarations.CUE_FLYING_EDGE,
            FxArgs.builder().flag("back", true).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.sound(Sounds.ITEM_TRIDENT_RETURN, 0.6F, 1.2F));
  }

  /** The sword as it left the hand, carried into {@link #run}. */
  private record Throw(ItemRef sword) {
  }

  @ConfigDescription("Sneak and left-click air at a distant creature to throw your sword at it and call it back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Nearest the aimed creature may be, in blocks; closer ones are a normal swing.", impact = "Higher values leave more of the close fight to plain swings.")
    double minRange = 5D;
    @ConfigDoc(value = "Farthest the aimed creature may be at levels 1, 2 and 3, in blocks.", impact = "Higher values throw farther.")
    double[] rangeByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "Share of your sword's attack damage with enchantments the throw deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] multiplierByLevel = {1.1D, 1.3D, 1.5D};
    @ConfigDoc(value = "Sword durability one throw costs.", impact = "Higher values wear the sword faster.")
    int durabilityCost = 2;
    @ConfigDoc(value = "Sundering shred stacks a hit adds.", impact = "Higher values split armor faster.")
    int shredStacks = 1;
    @ConfigDoc(value = "Speed of the flying blade, in blocks per tick.", impact = "Higher values land the throw sooner.")
    double flightSpeed = 2D;
    @ConfigDoc(value = "Width of the aim ray, in blocks.", impact = "Higher values forgive a looser aim.")
    double raySize = 0.3D;
    @ConfigDoc(value = "Points of the plain steel trail along the throw.", impact = "Visual only.")
    int trailPoints = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{3_000L, 2_500L, 2_000L};
    }
  }
}
