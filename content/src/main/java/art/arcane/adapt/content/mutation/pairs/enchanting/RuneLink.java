package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.golemancy.GolemGuardianCore;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/**
 * Enchanting leading Golemancy, third ability: while an inscribed Guardian golem defends you, part of every mob hit you
 * take moves to it and its runes strike the attacker back.
 */
public final class RuneLink extends PairAbility<RuneLink.Config> {
  private static final ThreadLocal<Boolean> SHARING = ThreadLocal.withInitial(() -> false);
  private static final double MIN_DAMAGE = 1.0E-6D;

  public RuneLink(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
  }

  /** True on the thread that is moving a hit onto a golem, so the golem's own thorns do not answer it a second time. */
  static boolean sharing() {
    return SHARING.get();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().range, 0), 2);
    statLore(v, Format.f(getConfig().returnPerLevel, 1), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !(e instanceof EntityDamageByEntityEvent hit) || e.damage() <= 0D || sharing()) {
      return;
    }
    LivingRef attacker = mob(hit);
    if (attacker == null || getActiveLevel(player) <= 0) {
      return;
    }
    GolemHandle guard = guard(player);
    if (guard != null) {
      fire(player, attacker, guard.entity().location(), false, new Link(hit, guard, attacker));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Link link = context(Link.class);
    if (link == null) {
      return Outcome.MISSED;
    }
    Config config = getConfig();
    EntityDamageEvent e = link.hit();
    PlayerRef player = use.player();
    MobRef golem = link.guard().entity();
    GolemInscription inscription = inscription();
    double golemCut = inscription == null ? 0D : inscription.protectionCut(golem);
    e.setDamage(e.damage() * (1D - golemCut * config.protectionShare));
    double taken = e.finalDamage();
    double room = golem.health() - golem.maxHealth() * config.floor;
    double moved = Math.min(taken * byLevel(config.shareByLevel, use.level()), room / Math.max(MIN_DAMAGE, 1D - golemCut));
    if (taken <= MIN_DAMAGE || moved <= MIN_DAMAGE) {
      return golemCut > 0D ? Outcome.QUIET : Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - moved / taken));
    SHARING.set(true);
    try {
      golem.damage(moved, link.attacker());
    } finally {
      SHARING.set(false);
    }
    int runes = Math.max(GolemInscription.sharpness(golem), GolemTooling.level(golem, Id.minecraft("thorns")));
    if (runes > 0 && link.attacker().isValid() && !link.attacker().isDead()) {
      AbilityDamage.deal(link.attacker(), runes * config.returnPerLevel, golem);
    }
    Loc at = golem.location().add(0D, golem.height() * 0.7D, 0D);
    FxArgs args = FxArgs.builder().entity("golem", golem.uuid()).entity("owner", player.uuid())
        .number("gyaw", golem.location().yaw()).number("gh", golem.height()).number("gw", golem.width()).build();
    EnchantingCues.play(this, at, EnchantingDeclarations.CUE_RUNE_LINK, args, FxPriority.COMBAT, player, (FxEmitter fx) -> fx
        .particle(Particles.ENCHANT, 8, 0, 0.3D, 0, 0.3D, 0.05D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_RESONATE, 0.4F, 1.3F));
    return Outcome.INSTANT;
  }

  private @org.jetbrains.annotations.Nullable GolemInscription inscription() {
    return owned(Signature.id(new MutationSlot(getSlot().pair(), AbilitySlot.FIRST)), GolemInscription.class);
  }

  /** The nearest inscribed Guardian golem defending the player that can still take a share, else the nearest one. */
  private GolemHandle guard(PlayerRef player) {
    Config config = getConfig();
    List<GolemHandle> near = OwnedGolems.within(player, player.location(), config.range,
        (GolemHandle handle) -> GolemGuardianCore.defendsOwner(handle) && handle.entity() != null && GolemInscription.carries(handle.entity()));
    for (GolemHandle handle : near) {
      MobRef golem = handle.entity();
      if (golem.health() > golem.maxHealth() * config.floor) {
        return handle;
      }
    }
    return near.isEmpty() ? null : near.get(0);
  }

  /** The mob that struck, through its arrow when it shot one; null for players, bound golems and anything else. */
  private static LivingRef mob(EntityDamageByEntityEvent hit) {
    EntityRef source = hit.damager() instanceof ProjectileRef shot && shot.shooter() != null ? shot.shooter() : hit.damager();
    if (!(source instanceof LivingRef living) || living instanceof PlayerRef || GolemancyRuntime.handle(living).isPresent()) {
      return null;
    }
    return living;
  }

  private record Link(EntityDamageByEntityEvent hit, GolemHandle guard, LivingRef attacker) {
  }

  @ConfigDescription("While an inscribed Guardian golem defends you, part of every mob hit moves to it and its runes strike back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each mob hit you take that moves to the golem at levels 1, 2 and 3.", impact = "Higher values move more of each hit onto the golem.")
    double[] shareByLevel = {0.25D, 0.35D, 0.45D};
    @ConfigDoc(value = "Share of its own health the golem is never taken below by this.", impact = "Higher values stop sharing sooner.")
    double floor = 0.2D;
    @ConfigDoc(value = "Blocks around you the golem must be within.", impact = "Higher values let a guard stand farther off.")
    double range = 8D;
    @ConfigDoc(value = "Damage the attacker takes for each Sharpness or Thorns level on the golem.", impact = "Higher values punish attackers more.")
    double returnPerLevel = 1D;
    @ConfigDoc(value = "Share of the golem's Protection cut you also gain against mob damage.", impact = "Higher values toughen you more.")
    double protectionShare = 0.5D;
  }
}
