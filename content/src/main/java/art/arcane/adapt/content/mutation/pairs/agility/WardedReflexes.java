package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDodge;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Agility leading Enchanting, third ability: while you sprint, slide, or have just air dashed or wall jumped, every
 * Protection-family level on your worn armor gives a chance to sidestep a melee hit entirely.
 */
public final class WardedReflexes extends PairAbility<WardedReflexes.Config> {
  private static final Id CUE = Id.adapt("agility/warded_reflexes");
  private static final List<Id> PROTECTIONS = List.of(EnchantBoost.PROTECTION, EnchantBoost.PROJECTILE_PROTECTION,
      EnchantBoost.BLAST_PROTECTION, EnchantBoost.FIRE_PROTECTION);
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final double[] PIECE_HEIGHT = {1.7D, 1.25D, 0.75D, 0.15D};

  public WardedReflexes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chancePerLevelByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().capByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().capByLevel, level) * getConfig().playerCapShare, 0), 3);
    statLore(v, Format.duration(getConfig().windowMillis, 0), 4);
  }

  /** Runs before the HIGHEST sidesteps and armor hooks, so a dodged blow never reaches them. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof LivingRef attacker)
        || (e.cause() != DamageCause.ENTITY_ATTACK && e.cause() != DamageCause.ENTITY_SWEEP_ATTACK)) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || !moving(player)) {
      return;
    }
    double chance = chance(protectionLevels(player), level, attacker instanceof PlayerRef);
    if (chance > 0D && ThreadLocalRandom.current().nextDouble() < chance) {
      fire(player, attacker, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    if (e == null || !(e.damager() instanceof LivingRef attacker)) {
      return Outcome.MISSED;
    }
    Loc stood = player.location();
    e.setCancelled(true);
    AgilityDodge.sidestep(this, player, attacker);
    flash(player, stood, attacker);
    return Outcome.QUIET;
  }

  /** The sidestep chance against one blow: per Protection-family level, held at the cap, which halves against players. */
  double chance(int protectionLevels, int level, boolean pvp) {
    double cap = byLevel(getConfig().capByLevel, level) * (pvp ? getConfig().playerCapShare : 1D);
    return Math.min(cap, protectionLevels * byLevel(getConfig().chancePerLevelByLevel, level));
  }

  /** Protection, Projectile, Blast and Fire Protection levels summed over the four worn armor pieces. */
  static int protectionLevels(PlayerRef player) {
    int levels = 0;
    for (EquipmentSlot slot : ARMOR) {
      levels += protection(player.equipment(slot));
    }
    return levels;
  }

  private static int protection(ItemRef piece) {
    if (piece == null || piece.isEmpty()) {
      return 0;
    }
    int levels = 0;
    for (Id enchantment : PROTECTIONS) {
      levels += Math.max(0, piece.enchantmentLevel(enchantment));
    }
    return levels;
  }

  /** Sprinting, in a Slipstream slide, or within the window after an air dash or wall jump. */
  private boolean moving(PlayerRef player) {
    return player.isSprinting() || AgilityMoves.sliding(player) || AgilityMoves.movedWithin(player,
        getConfig().windowMillis, AgilityMoves.MoveKind.DASH, AgilityMoves.MoveKind.WALL_JUMP);
  }

  /** The rune lights on the most warded armor piece, on the side the blow came from. */
  private void flash(PlayerRef player, Loc stood, LivingRef attacker) {
    int best = 0;
    int bestLevels = -1;
    for (int i = 0; i < ARMOR.size(); i++) {
      int levels = protection(player.equipment(ARMOR.get(i)));
      if (levels > bestLevels) {
        best = i;
        bestLevels = levels;
      }
    }
    double height = PIECE_HEIGHT[best];
    Vec3 from = attacker.location().position().subtract(stood.position()).withY(0D);
    Vec3 toward = from.lengthSquared() <= 1.0E-6D ? stood.direction().withY(0D) : from.normalize();
    FxCue cue = new FxCue(CUE, AgilityMoves.args(this).number("height", height).vector("from", toward).build());
    cue(stood, cue, FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, getConfig().fallbackGlyphs, toward.x() * 0.3D, height, toward.z() * 0.3D, 0.15D, 0.4D)
        .particle(ParticleSpec.dust(SkillMaterial.ENCHANTING_INK, 0.6F), 2, toward.x() * 0.3D, height, toward.z() * 0.3D,
            0.08D, 0D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.3F, 1.6F));
  }

  @ConfigDescription("While you move fast, Protection enchantments on your armor give a chance to sidestep melee hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sidestep chance per Protection-family enchantment level on worn armor at levels 1, 2 and 3.", impact = "Higher values sidestep more blows.")
    double[] chancePerLevelByLevel = {0.02D, 0.03D, 0.04D};
    @ConfigDoc(value = "Highest sidestep chance against mobs at levels 1, 2 and 3.", impact = "Higher values let heavily warded armor dodge more.")
    double[] capByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Share of the cap that holds against player attackers.", impact = "Higher values dodge players more often.")
    double playerCapShare = 0.5D;
    @ConfigDoc(value = "Milliseconds after an air dash or wall jump that still count as moving fast.", impact = "Higher values keep the ward up longer after a move.")
    long windowMillis = 2_000L;
    @ConfigDoc(value = "Enchant glyph particles in the rune flash on plain clients.", impact = "Higher values draw a busier flash.")
    int fallbackGlyphs = 6;
  }
}
