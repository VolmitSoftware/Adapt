package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PathSweep;
import art.arcane.adapt.content.mutation.pairs.WeaponStrike;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Agility, first ability: an Air Dash with a melee weapon in hand strikes every creature it passes
 * with a share of the weapon's attack and all of its damage enchantments, and at the top level a dash kill readies
 * another dash once per airtime.
 */
public final class Windcut extends PairAbility<Windcut.Config> {
  private static final Set<UUID> STRIKING = ConcurrentHashMap.newKeySet();

  private final Map<UUID, Subscription> sweeps = new ConcurrentHashMap<>();
  private final Set<UUID> rearmed = ConcurrentHashMap.newKeySet();

  public Windcut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
    AgilityDash.onDash(getId(), this::dashed);
  }

  /** Whether this player's Windcut strike is being dealt right now, so a melee reader can count it as their swing. */
  static boolean striking(PlayerRef player) {
    return !STRIKING.isEmpty() && STRIKING.contains(player.uuid());
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().weaponShareByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().maxTargetsByLevel, level), 2);
    statLore(v, onOff(level >= getConfig().rearmAtLevel), 3);
  }

  private void dashed(AgilityDash.DashStart start) {
    PlayerRef player = start.player();
    if (!isRuntimeRegistered() || getActiveLevel(player) <= 0 || !ItemKinds.isMelee(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, player.location(), false, start);
  }

  @Override
  public Outcome run(BlockUse use) {
    AgilityDash.DashStart start = context(AgilityDash.DashStart.class);
    PlayerRef player = use.player();
    ItemRef weapon = player.inventory().mainHand();
    if (start == null || !ItemKinds.isMelee(weapon)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    Vec3 direction = heading(start.direction(), player);
    ItemRef held = weapon.copy();
    double share = byLevel(getConfig().weaponShareByLevel, level);
    Vec3 push = direction.multiply(getConfig().pushSpeed).withY(getConfig().pushLift);
    Rgb rune = EnchantingPairKit.runeColor(mainEnchantment(held));
    int[] landed = {0};
    Subscription previous = sweeps.remove(player.uuid());
    if (previous != null) {
      previous.cancel();
    }
    Subscription sweep = PathSweep.track(player, getConfig().hitRadius, getConfig().sweepTicks,
        byLevel(getConfig().maxTargetsByLevel, level),
        (PlayerRef mover, LivingRef target) -> strike(mover, target, held, share, push, level, rune, landed));
    sweeps.put(player.uuid(), sweep);
    dashFx(player, direction, rune);
    return Outcome.QUIET;
  }

  private boolean strike(PlayerRef player, LivingRef target, ItemRef weapon, double share, Vec3 push, int level, Rgb rune,
                         int[] landed) {
    boolean struck;
    STRIKING.add(player.uuid());
    try {
      struck = WeaponStrike.strike(this, player, target, weapon, share, share * getConfig().playerShare, push);
    } finally {
      STRIKING.remove(player.uuid());
    }
    if (!struck) {
      return false;
    }
    hitFx(player, target, push, rune, landed[0]++ < Signature.ACCENT_CAP);
    if (target.isDead() && level >= getConfig().rearmAtLevel && !(target instanceof PlayerRef)
        && !Mutations.farmed(player, target) && rearmed.add(player.uuid()) && !AgilityDash.refundAirCharge(player)) {
      rearmed.remove(player.uuid());
    }
    return true;
  }

  private void dashFx(PlayerRef player, Vec3 direction, Rgb rune) {
    Loc at = player.location();
    EnchantingCues.play(this, at, EnchantingDeclarations.CUE_WINDCUT,
        FxArgs.builder().vector("direction", direction).color("rune", rune).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx
            .particle(Particles.ENCHANT, 4, direction.x() * 0.6D, 0.9D, direction.z() * 0.6D, 0.2D, 0.05D)
            .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.3F, 1.2F));
    float yaw = (float) Math.atan2(-direction.x(), direction.z());
    EnchantingPairKit.packMark(this, at.add(0D, 0.9D, 0D), player, PackLook.STREAK, SkillMaterial.AGILITY_AIR,
        new Vec3(0.4D, 0.4D, 0.4D), Quat.axisAngle(0F, 1F, 0F, yaw), 8);
  }

  private void hitFx(PlayerRef player, LivingRef target, Vec3 push, Rgb rune, boolean voiced) {
    Loc contact = FxAnchors.contact(target, player.location());
    Vec3 cut = new Vec3(push.x(), 0D, push.z());
    EnchantingCues.play(this, contact, EnchantingDeclarations.CUE_WINDCUT_HIT,
        FxArgs.builder().vector("direction", cut).color("rune", rune).flag("voice", voiced).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> {
          fx.particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.15D, 0.2D)
              .particle(Particles.ENCHANT, 3, 0D, 0.2D, 0D, 0.15D, 0.1D);
          if (voiced) {
            fx.sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 1.4F);
          }
        });
    EnchantingPairKit.packMark(this, contact, player, PackLook.GLYPH, rune, new Vec3(0.3D, 0.3D, 0.3D), Quat.IDENTITY, 6);
  }

  /** The weapon's damage enchantment the streak takes its colour from: the highest level, else the first one. */
  private static Id mainEnchantment(ItemRef weapon) {
    Id best = Id.minecraft("sharpness");
    int top = 0;
    for (Map.Entry<Id, Integer> enchant : weapon.enchantments().entrySet()) {
      if (enchant.getValue() > top) {
        top = enchant.getValue();
        best = enchant.getKey();
      }
    }
    return best;
  }

  private static Vec3 heading(Vec3 thrown, PlayerRef player) {
    Vec3 flat = new Vec3(thrown.x(), 0D, thrown.z());
    if (flat.lengthSquared() < 1.0E-6D) {
      flat = player.location().direction().withY(0D);
    }
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!rearmed.isEmpty() && e.player().isOnGround()) {
      rearmed.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    rearmed.remove(id);
    Subscription sweep = sweeps.remove(id);
    if (sweep != null) {
      sweep.cancel();
    }
  }

  @Override
  public void unregister() {
    for (Subscription sweep : sweeps.values()) {
      sweep.cancel();
    }
    sweeps.clear();
    super.unregister();
  }

  @ConfigDescription("An Air Dash with a melee weapon strikes every creature it passes with the weapon's enchantments.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your attack damage each creature passed takes at levels 1, 2 and 3, before the weapon's damage enchantments.", impact = "Higher values hit harder.")
    double[] weaponShareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Most creatures one dash strikes at levels 1, 2 and 3.", impact = "Higher values cut through bigger packs.")
    int[] maxTargetsByLevel = {3, 4, 6};
    @ConfigDoc(value = "Share of the strike a player takes.", impact = "Higher values make the dash stronger in PvP.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Lowest level at which killing a natural mob readies another dash, once per airtime.", impact = "Lower values bring the re-arm earlier.")
    int rearmAtLevel = 3;
    @ConfigDoc(value = "Blocks around the dash path a creature's body may be and still be struck.", impact = "Higher values strike creatures farther from the line.")
    double hitRadius = 1.2D;
    @ConfigDoc(value = "Ticks after the dash starts that the path keeps striking.", impact = "Higher values strike along a longer stretch.")
    int sweepTicks = 8;
    @ConfigDoc(value = "Speed each struck creature is pushed along the dash, in blocks per tick.", impact = "Higher values throw creatures farther.")
    double pushSpeed = 0.3D;
    @ConfigDoc(value = "Upward speed each struck creature is given.", impact = "Higher values lift creatures more.")
    double pushLift = 0.1D;
  }
}
