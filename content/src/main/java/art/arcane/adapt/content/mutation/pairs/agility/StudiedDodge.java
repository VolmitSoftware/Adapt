package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDodge;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Agility leading Discovery, third ability: shots from a species you have hunted miss more the more of it you have
 * killed, even while you walk or stand. The chance is this ability's base chance times Explorer's Luck's bank against
 * the species over its cap, raised while you sprint. Bosses and players get no more than Untouchable's own sprint
 * dodge.
 */
public final class StudiedDodge extends PairAbility<StudiedDodge.Config> {
  private static final Id CUE = Id.adapt("agility/studied_dodge");
  private static final String DODGES = "agility.untouchable.dodges";

  public StudiedDodge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
    requires(Untouchable.ID, ExplorersLuck.ID);
    Untouchable.extraDodge(getId(), this::walkingChance);
    Untouchable.onSidestep(this::sidestepped);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().baseChanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().sprintMultiplierByLevel, level), 2) + "x", 2);
    statLore(v, Format.pc(getConfig().maxChance, 0), 3);
  }

  /** How well the player knows the shooter's species, 0 to 1; 0 for players, bosses and shooters that are not alive. */
  private double knowledge(PlayerRef player, @Nullable EntityRef shooter) {
    ExplorersLuck luck = PairAbility.owned(ExplorersLuck.ID, ExplorersLuck.class);
    if (luck == null || !(shooter instanceof LivingRef living) || shooter instanceof PlayerRef || TargetRules.isBoss(living)) {
      return 0D;
    }
    return luck.knowledge(player, living.type());
  }

  /** The chance this ability dodges a shot from {@code shooter}; Untouchable's own sprint chance is not part of it. */
  private double chance(PlayerRef player, int level, @Nullable EntityRef shooter, boolean sprinting) {
    double chance = byLevel(getConfig().baseChanceByLevel, level) * knowledge(player, shooter);
    if (sprinting) {
      chance *= byLevel(getConfig().sprintMultiplierByLevel, level);
    }
    return Math.min(getConfig().maxChance, chance);
  }

  /** Untouchable's chance for a walking or standing target, read by its sidestep. */
  private Double walkingChance(PlayerRef player, ProjectileRef shot) {
    int level = isRuntimeRegistered() ? getActiveLevel(player) : 0;
    return level <= 0 ? 0D : chance(player, level, shot.shooter(), false);
  }

  /** Untouchable sidestepped a shot at a walking player on this ability's chance: show whose kind it was. */
  private void sidestepped(PlayerRef player, ProjectileRef shot) {
    if (isRuntimeRegistered() && !player.isSprinting() && getActiveLevel(player) > 0 && knowledge(player, shot.shooter()) > 0D) {
      fire(player, shot.shooter(), player.location(), false, shot);
    }
  }

  /** Runs before Untouchable's HIGHEST sidestep and tops its sprint chance up to this ability's sprint chance. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef shot)
        || !player.isSprinting()) {
      return;
    }
    int level = getActiveLevel(player);
    Untouchable guard = AgilityMoves.untouchable();
    int guardLevel = AgilityMoves.level(guard, player);
    if (level <= 0 || guardLevel <= 0) {
      return;
    }
    double own = guard.getDodgeChance(guardLevel);
    double wanted = chance(player, level, shot.shooter(), true);
    if (wanted <= own || own >= 1D) {
      return;
    }
    if (ThreadLocalRandom.current().nextDouble() < (wanted - own) / (1D - own)) {
      fire(player, shot.shooter(), player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    ProjectileRef shot = hit != null && hit.damager() instanceof ProjectileRef damager ? damager : context(ProjectileRef.class);
    if (shot == null) {
      return Outcome.MISSED;
    }
    if (hit != null) {
      hit.setCancelled(true);
      AgilityDodge.sidestep(this, player, shot);
      AdaptApi.players().find(player).ifPresent((PlayerProfile profile) -> profile.addStat(DODGES, 1D));
    }
    double known = knowledge(player, shot.shooter());
    Rgb tint = blend(SkillMaterial.AGILITY_AIR, SkillMaterial.DISCOVERY_BRASS, known);
    Vec3 from = shot.velocity().lengthSquared() <= 1.0E-6D ? Vec3.ZERO : shot.velocity().normalize();
    cue(player, new FxCue(CUE, FxArgs.builder().number("known", known).vector("from", from).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.dustBurst(tint, getConfig().fallbackDust, 0.35D, 0.9F));
    return Outcome.QUIET;
  }

  private static Rgb blend(Rgb from, Rgb to, double share) {
    double t = Math.max(0D, Math.min(1D, share));
    return new Rgb((int) Math.round(from.red() + (to.red() - from.red()) * t),
        (int) Math.round(from.green() + (to.green() - from.green()) * t),
        (int) Math.round(from.blue() + (to.blue() - from.blue()) * t));
  }

  @ConfigDescription("Shots from species you have hunted miss you more the more of them you have killed, even standing still.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Dodge chance against a species whose Explorer's Luck bank is full, while walking or standing, at levels 1, 2 and 3.", impact = "Higher values dodge hunted species more often.")
    double[] baseChanceByLevel = {0.5D, 0.7D, 0.9D};
    @ConfigDoc(value = "How much the chance rises while you sprint, as a multiple, at levels 1, 2 and 3.", impact = "Higher values dodge more while sprinting.")
    double[] sprintMultiplierByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Highest dodge chance this ability gives, so a volley can still land.", impact = "Higher values let hunted species miss almost every shot.")
    double maxChance = 0.95D;
    @ConfigDoc(value = "Dust specks in the sidestep cloud on plain clients.", impact = "Higher values draw a thicker cloud.")
    int fallbackDust = 6;
  }
}
