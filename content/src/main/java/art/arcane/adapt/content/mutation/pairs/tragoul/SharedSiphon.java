package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSoulSiphon;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * TragOul leading Taming, first ability: health Will of Pain drains and Soul Siphon heals past your full health goes
 * to your most hurt pet nearby instead of being lost.
 */
public final class SharedSiphon extends PairAbility<SharedSiphon.Config> {
  private static final Id WOLF_PANT = Id.minecraft("entity.wolf.pant");
  private final OverflowHealWindow window = new OverflowHealWindow();

  public SharedSiphon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glistering_melon_slice"));
    requires(TragoulSoulSiphon.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof LivingRef victim)) {
      return;
    }
    if (victim instanceof PlayerRef player && getActiveLevel(player) > 0) {
      LivingRef attacker = OverflowHeal.attacker(e, player);
      if (attacker != null) {
        share(player, attacker, OverflowHeal.drainOverflow(player, e, attacker));
      }
    }
    PlayerRef dealer = OverflowHeal.dealer(e);
    if (dealer != null && getActiveLevel(dealer) > 0) {
      share(dealer, victim, OverflowHeal.siphonOverflow(dealer, e, victim));
    }
  }

  private void share(PlayerRef player, LivingRef source, double overflow) {
    if (overflow <= 0D) {
      return;
    }
    boolean farmed = Mutations.farmed(player, source);
    if (window.open(player.uuid())) {
      if (!farmed) {
        mend(player, getActiveLevel(player), overflow);
      }
      return;
    }
    fire(player, null, player.location(), farmed, new Overflow(overflow));
  }

  @Override
  public Outcome run(BlockUse use) {
    Overflow overflow = context(Overflow.class);
    PlayerRef player = use.player();
    if (overflow == null || !mend(player, use.level(), overflow.health())) {
      return Outcome.MISSED;
    }
    window.start(player.uuid(), getConfig().quietTicks);
    return Outcome.lasting(player, getConfig().quietTicks);
  }

  @Override
  public void unregister() {
    window.clear();
    super.unregister();
  }

  private boolean mend(PlayerRef player, int level, double overflow) {
    LivingRef pet = mostHurtPet(player, byLevel(getConfig().reachByLevel, level));
    if (pet == null) {
      return false;
    }
    double missing = pet.maxHealth() - pet.health();
    pet.setHealth(pet.health() + Math.min(missing, overflow * byLevel(getConfig().shareByLevel, level)));
    Loc chest = player.location().add(0D, 1D, 0D);
    Loc petChest = pet.location().add(0D, pet.height() * 0.8D, 0D);
    Id species = pet.type();
    TragoulCues.play(this, chest, TragOulDeclarations.CUE_SIPHON_LINK,
        TragoulCues.toward(chest, petChest).id("species", species).build(), FxPriority.TRANSITION, player,
        (FxEmitter ignored) -> fx(petChest, FxPriority.TRANSITION, FxKind.AESTHETIC, player)
            .burst(Particles.HEART, 2, 0.3D)
            .sound(SpeciesSounds.of(species, SpeciesSounds.Voice.AMBIENT).orElse(WOLF_PANT), 0.4F, 1.4F));
    return true;
  }

  private static @Nullable LivingRef mostHurtPet(PlayerRef player, double reach) {
    LivingRef hurt = null;
    double lowest = 1D;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (!(entity instanceof LivingRef pet) || pet instanceof PlayerRef || pet.isDead()
          || !player.uuid().equals(pet.tameOwner())) {
        continue;
      }
      double maximum = pet.maxHealth();
      double fraction = maximum <= 0D ? 1D : pet.health() / maximum;
      if (fraction < lowest) {
        lowest = fraction;
        hurt = pet;
      }
    }
    return hurt;
  }

  private record Overflow(double health) {
  }

  @ConfigDescription("Will of Pain and Soul Siphon healing past your full health heals your most hurt pet nearby.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the spare healing the pet gets at levels 1, 2 and 3.", impact = "Higher values heal pets more.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Blocks around you a pet can be to share the healing, at levels 1, 2 and 3.", impact = "Higher values reach pets farther off.")
    double[] reachByLevel = {10D, 15D, 20D};
    @ConfigDoc(value = "Ticks after a pet is healed in which further healing plays no new cue.", impact = "Higher values keep a long fight quieter.")
    int quietTicks = 60;
  }
}
