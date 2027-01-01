package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilityDodge;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Crafting leading Agility, first ability: armor you made is cut for running. A melee, projectile or explosion hit
 * that lands just after an Air Dash, a wall jump, a Vault or a slide misses you, and each dodge wears that armor.
 */
public final class CutForMotion extends PairAbility<CutForMotion.Config> {
  private static final Id BREEZE_JUMP = Id.minecraft("entity.breeze.jump");
  private static final Id LEATHER = Id.minecraft("leather");
  private static final AgilityMoves.MoveKind[] WINDOW_MOVES = {AgilityMoves.MoveKind.DASH,
      AgilityMoves.MoveKind.WALL_JUMP, AgilityMoves.MoveKind.VAULT, AgilityMoves.MoveKind.SLIDE};

  public CutForMotion(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
    requires(AgilityAirDash.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 2), 1);
    statLore(v, byLevel(getConfig().wearByLevel, level), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !getConfig().dodgeableCauses.contains(e.cause().name())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || Forging.markedArmor(player).isEmpty()
        || !AgilityMoves.movedWithin(player, byLevel(getConfig().windowMillisByLevel, level), WINDOW_MOVES)) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent hit = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    if (hit == null || hit.isCancelled()) {
      return Outcome.MISSED;
    }
    List<ItemRef> armor = Forging.markedArmor(player);
    if (armor.isEmpty() || !Forging.wear(player, armor, byLevel(getConfig().wearByLevel, use.level()))) {
      return Outcome.MISSED;
    }
    hit.setCancelled(true);
    Vec3 from = source(hit, player);
    Vec3 away = player.location().position().subtract(from).withY(0D);
    if (away.lengthSquared() <= 1.0E-6D) {
      away = player.location().direction().withY(0D).multiply(-1D);
    }
    Vec3 line = away.lengthSquared() <= 1.0E-6D ? new Vec3(0D, 0D, 1D) : away.normalize();
    Vec3 side = new Vec3(-line.z(), 0D, line.x());
    if (player.velocity().withY(0D).dot(side) < 0D) {
      side = side.multiply(-1D);
    }
    Vec3 slip = side.add(line.multiply(getConfig().awayShare)).normalize();
    AgilityDodge.sidestepFrom(this, player, slip, getConfig().slipBlocks);
    dodged(player, line, use.level());
    return Outcome.QUIET;
  }

  /** Where the hit came from: the damager, else the damage location, else straight ahead. */
  private static Vec3 source(EntityDamageEvent hit, PlayerRef player) {
    if (hit instanceof EntityDamageByEntityEvent byEntity) {
      EntityRef damager = byEntity.damager();
      return damager.location().position();
    }
    Loc at = hit.damageLocation();
    return at != null ? at.position() : player.location().position().add(player.location().direction().withY(0D));
  }

  private void dodged(PlayerRef player, Vec3 line, int level) {
    long cooldown = cooldownMillis(level);
    HudStatus.cooldown(player, this, cooldown);
    ItemRef chest = player.inventory().armor(EquipmentSlot.CHEST);
    ItemRef chip = chest == null || chest.isEmpty() ? AdaptApi.platform().host().items().create(LEATHER, 1) : chest;
    Vec3 toward = line.multiply(-1D);
    Loc contact = player.location().add(toward.multiply(getConfig().contactReach)).add(0D, getConfig().contactHeight, 0D);
    cue(player, new FxCue(CraftingPairCues.CUT_FOR_MOTION, FxArgs.builder().vector("from", toward).id("chip", chip.type()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.CLOUD, 4, toward.x() * getConfig().contactReach, getConfig().contactHeight,
                toward.z() * getConfig().contactReach, 0.12D, 0.02D)
            .particle(Particles.itemCrack(chip), 4,
                toward.x() * getConfig().contactReach, getConfig().contactHeight, toward.z() * getConfig().contactReach,
                0.1D, 0.06D)
            .chord(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.7F, 1.7F, BREEZE_JUMP, 0.5F, 1.3F));
    GuardFx.packCard(this, contact, player, PackLook.FRAGMENT, SkillMaterial.CRAFTING_WARM_IRON, 0.25D,
        GuardFx.facing(toward), 6, (PlayerRef viewer) -> true);
  }

  @ConfigDescription("A hit that lands just after an agility move misses you while you wear armor you crafted.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds after an Air Dash, wall jump, Vault or slide that a hit is dodged, at levels 1, 2 and 3.", impact = "Higher values give a longer dodge window after each move.")
    long[] windowMillisByLevel = {500L, 600L, 750L};
    @ConfigDoc(value = "Durability worn from your marked armor per dodge at levels 1, 2 and 3, taken from Masterwork bonus first.", impact = "Higher values wear the armor faster.")
    int[] wearByLevel = {8, 6, 4};
    @ConfigDoc(value = "Damage causes a dodge can cancel, by name.", impact = "Adding causes lets more kinds of damage be dodged.")
    List<String> dodgeableCauses = new ArrayList<>(List.of(DamageCause.ENTITY_ATTACK.name(), DamageCause.ENTITY_SWEEP_ATTACK.name(),
        DamageCause.PROJECTILE.name(), DamageCause.BLOCK_EXPLOSION.name(), DamageCause.ENTITY_EXPLOSION.name()));
    @ConfigDoc(value = "Blocks the dodge slips you sideways.", impact = "Higher values throw you farther out of the hit.")
    double slipBlocks = 1D;
    @ConfigDoc(value = "Share of the slip that points away from the source rather than to the side.", impact = "Higher values slip back more than sideways.")
    double awayShare = 0.4D;
    @ConfigDoc(value = "Blocks toward the source where the missed hit is drawn.", impact = "Higher values draw the puff farther out.")
    double contactReach = 0.6D;
    @ConfigDoc(value = "Height above the feet where the missed hit is drawn.", impact = "Higher values draw the puff higher on the body.")
    double contactHeight = 1.1D;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
