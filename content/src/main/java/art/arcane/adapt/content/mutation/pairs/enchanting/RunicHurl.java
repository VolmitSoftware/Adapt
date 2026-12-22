package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Enchanting leading Axes, second ability: a Worldsplitter throw cuts through creatures on its way out, adds the axe's
 * damage enchantments to every hit, fills each creature's shred and sets off Sunder Rune on the ones already full.
 */
public final class RunicHurl extends PairAbility<RunicHurl.Config> {
  private final Map<UUID, Hurl> hurls = new ConcurrentHashMap<>();
  private final List<Subscription> subscriptions;

  public RunicHurl(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("trident"));
    subscriptions = List.of(
        Worldsplitter.contributePierce(getId(), this::pierces),
        Worldsplitter.onHit(this::hit),
        Worldsplitter.onThrown(getId(), this::thrown));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().piercesByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().bonusFactorByLevel, level), 0), 2);
  }

  private int pierces(PlayerRef player) {
    int level = isRuntimeRegistered() ? getActiveLevel(player) : 0;
    return level <= 0 ? 0 : byLevel(getConfig().piercesByLevel, level);
  }

  private void thrown(PlayerRef player, UUID axe, Vec3 direction, int sourceSlot) {
    if (!isRuntimeRegistered() || getActiveLevel(player) <= 0) {
      return;
    }
    hurls.put(player.uuid(), new Hurl(thrownStack(player, axe), new AtomicInteger()));
  }

  /** The stack in flight as it just left the hand, else its recovery stamp, else the main hand. */
  private static ItemRef thrownStack(PlayerRef player, UUID axe) {
    AxesKit.Launched launched = AxesKit.justThrown(player);
    if (launched != null && launched.id().equals(axe) && launched.item() != null && !launched.item().isEmpty()) {
      return launched.item();
    }
    ItemRef carried = AxesKit.carriedAxe(player, axe);
    return carried == null ? player.inventory().mainHand().copy() : carried;
  }

  private void hit(PlayerRef owner, LivingRef target, Worldsplitter.Phase phase, boolean killed) {
    Hurl hurl = hurls.get(owner.uuid());
    if (!isRuntimeRegistered() || hurl == null || killed || target.isDead() || getActiveLevel(owner) <= 0) {
      return;
    }
    fire(owner, target, target.location(), false, new Cut(hurl, target, phase));
  }

  @Override
  public Outcome run(BlockUse use) {
    Cut cut = context(Cut.class);
    PlayerRef player = use.player();
    if (cut == null || !TargetRules.harmable(this, player, cut.target())) {
      return Outcome.MISSED;
    }
    LivingRef target = cut.target();
    boolean againstPlayer = target instanceof PlayerRef;
    if (againstPlayer && cut.hurl().players().incrementAndGet() > getConfig().maxPlayers) {
      return Outcome.MISSED;
    }
    ItemRef axe = cut.hurl().axe();
    double bonus = byLevel(getConfig().bonusFactorByLevel, use.level())
        * EnchantBoost.damageBonus(axe.enchantments(), target, null, againstPlayer);
    if (bonus > 0D) {
      AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, bonus, player));
    }
    boolean detonated = false;
    boolean filled = false;
    if (SunderRune.full(player, target)) {
      SunderRune rune = sunderRune();
      detonated = rune != null && rune.detonate(player, target, axe);
    } else {
      SunderingCleave cleave = AxesKit.sunderingCleave(player);
      if (cleave != null) {
        int cap = cleave.getMaxStacks(cleave.getActiveLevel(player));
        filled = AxesKit.addSunder(player, target, cap - cleave.stacks(player, target)) > 0
            || cleave.stacks(player, target) >= cap;
      }
    }
    cutFx(player, target, cut.phase(), SunderRune.mainEnchantment(axe), filled, detonated);
    return Outcome.QUIET;
  }

  private SunderRune sunderRune() {
    return PairAbility.owned(Signature.id(new MutationSlot(getSlot().pair(), AbilitySlot.FIRST)), SunderRune.class);
  }

  private void cutFx(PlayerRef player, LivingRef target, Worldsplitter.Phase phase, Id enchantment, boolean filled,
                     boolean detonated) {
    Loc contact = FxAnchors.contact(target, player.location());
    Rgb rune = EnchantingPairKit.runeColor(enchantment);
    Vec3 away = contact.position().subtract(player.location().position()).withY(0D);
    Vec3 flight = away.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : away.normalize();
    Vec3 direction = phase == Worldsplitter.Phase.RETURN ? flight.multiply(-1D) : flight;
    EnchantingCues.play(this, contact, EnchantingDeclarations.CUE_RUNIC_HURL,
        FxArgs.builder().color("rune", rune).vector("direction", direction).flag("filled", filled)
            .flag("burst", detonated).build(), FxPriority.COMBAT, player, (FxEmitter fx) -> {
          fx.particle(Particles.ENCHANT, 4, 0D, 0.2D, 0D, 0.2D, 0.2D);
          fx.sound(detonated ? Sounds.BLOCK_AMETHYST_CLUSTER_BREAK : Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.6F, 1.1F);
        });
    EnchantingPairKit.packMark(this, contact, player, filled || detonated ? PackLook.CRACK : PackLook.GLYPH, rune,
        new Vec3(0.3D, 0.3D, 0.3D), Quat.IDENTITY, 6);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hurls.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    hurls.clear();
    super.unregister();
  }

  /** One throw: the axe it carries and the players it has cut so far. */
  private record Hurl(ItemRef axe, AtomicInteger players) {
  }

  /** One creature a throw struck, carried into {@link #run}. */
  private record Cut(Hurl hurl, LivingRef target, Worldsplitter.Phase phase) {
  }

  @ConfigDescription("A Worldsplitter throw cuts through creatures, adds the axe's enchantments to every hit, fills shred and sets off Sunder Rune.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Creatures the outbound flight passes through before it stops, at levels 1, 2 and 3.", impact = "Higher values cut through bigger packs.")
    int[] piercesByLevel = {3, 5, 8};
    @ConfigDoc(value = "Share of the axe's Sharpness, Smite or Bane bonus each creature the throw hits takes on top, at levels 1, 2 and 3.", impact = "Higher values make the throw hit harder.")
    double[] bonusFactorByLevel = {1.0D, 1.25D, 1.5D};
    @ConfigDoc(value = "Most players one throw cuts with the bonus, the shred fill and the detonation.", impact = "Higher values make throws stronger in PvP.")
    int maxPlayers = 3;
  }
}
