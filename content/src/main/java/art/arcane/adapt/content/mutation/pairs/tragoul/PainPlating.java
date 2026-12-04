package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * TragOul leading Agility, third ability: Thorns damage you send back plates you in Armor-Up armor, even standing
 * still. The plating falls away once the fight goes quiet.
 */
public final class PainPlating extends PairAbility<PainPlating.Config> {
  private static final String SLOT = "plating";
  private final Map<UUID, Plating> plating = playerState();

  public PainPlating(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
    requires(CrimsonTide.ID, AgilityArmorUp.ID);
    needs(PlatformNeed.attribute(Attributes.ARMOR));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().armorPerPointByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().maxArmor, 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef attacker = ThornsHits.attacker(e);
    if (attacker != null && ThornsHits.thorns(player) > 0D && ThornsHits.level(player, AgilityArmorUp.ID) > 0) {
      fire(player, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef attacker = use.target();
    if (attacker == null || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    int hold = getConfig().holdTicks;
    Plating current = plating.get(player.uuid());
    double before = current == null || current.until() < now ? 0D : current.armor();
    double armor = Math.min(getConfig().maxArmor,
        before + (ThornsHits.thorns(player) * byLevel(getConfig().armorPerPointByLevel, use.level())));
    if (armor <= 0D) {
      return Outcome.MISSED;
    }
    plating.put(player.uuid(), new Plating(armor, now + (hold * 50L)));
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ARMOR, armor,
        AttributeOperation.ADD_VALUE, hold);
    TragoulCues.play(this, player.location(), TragOulDeclarations.CUE_PAIN_PLATING, FxArgs.EMPTY, FxPriority.COMBAT,
        player, (FxEmitter fx) -> fx.particle(Particles.CRIT, 4, 0D, 1D, 0D, 0.3D, 0D));
    TragoulCues.layer(player, LayerSpec.of(TragOulDeclarations.LAYER_PAIN_PLATING)
        .value((int) Math.ceil(armor)).forTicks(hold));
    return Outcome.lasting(player, hold);
  }

  private record Plating(double armor, long until) {
  }

  @ConfigDescription("Thorns damage you send back builds Armor-Up armor, even standing still.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor gained per point of Thorns damage, at levels 1, 2 and 3.", impact = "Higher values plate you faster.")
    double[] armorPerPointByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most armor the plating gives; matches a full Armor-Up.", impact = "Higher values let the plating grow thicker.")
    double maxArmor = 7.5D;
    @ConfigDoc(value = "Ticks the plating stays after the last Thorns hit.", impact = "Higher values keep the armor between hits longer.")
    int holdTicks = 100;

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 1_000L, 1_000L};
    }
  }
}
