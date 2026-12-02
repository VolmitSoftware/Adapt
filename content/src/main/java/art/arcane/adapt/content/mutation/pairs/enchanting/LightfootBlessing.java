package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Agility, third ability: an enchant of 3 levels or more leaves you light on your feet for a
 * while, jumping higher and landing softer.
 */
public final class LightfootBlessing extends PairAbility<LightfootBlessing.Config> {
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");

  private final Map<UUID, Blessing> blessed = new ConcurrentHashMap<>();

  public LightfootBlessing(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().durationMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().fallCutByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EnchantItemEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || e.enchantsToAdd().isEmpty() || e.expLevelCost() < getConfig().minimumCost) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (context(EnchantItemEvent.class) == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().durationMillisByLevel, use.level());
    blessed.put(player.uuid(), new Blessing(System.currentTimeMillis() + millis, byLevel(getConfig().fallCutByLevel, use.level())));
    int amplifier = byLevel(getConfig().jumpAmplifierByLevel, use.level());
    AdaptAttributeService attributes = AdaptAttributeService.get();
    if (EnchantingCues.registered() && !attributes.isEmulated(Attributes.JUMP_STRENGTH)
        && !attributes.isEmulated(Attributes.SAFE_FALL_DISTANCE) && player.hasAttribute(Attributes.SAFE_FALL_DISTANCE)) {
      attributes.applyTimed(player, getId().toString(), "jump", Attributes.JUMP_STRENGTH, 0.1D * (amplifier + 1),
          AttributeOperation.ADD_VALUE, millis / 50L);
      attributes.applyTimed(player, getId().toString(), "fall", Attributes.SAFE_FALL_DISTANCE, amplifier + 1D,
          AttributeOperation.ADD_VALUE, millis / 50L);
    } else {
      player.addEffect(EffectInstance.of(JUMP_BOOST, (int) (millis / 50L), amplifier));
    }
    EnchantingCues.play(this, player.location(), EnchantingDeclarations.CUE_FEATHER_LAND,
        FxArgs.builder().id("p", AdaptParticles.GUST.type()).integer("count", 8).flag("jump", true).build(), FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx.particle(Particles.CLOUD, 10, 0, 0.1D, 0, 0.4D, 0.02D));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Blessing blessing = blessed.get(player.uuid());
    if (blessing == null) {
      return;
    }
    if (blessing.endsAt() <= System.currentTimeMillis()) {
      blessed.remove(player.uuid(), blessing);
      return;
    }
    e.setDamage(e.damage() * (1D - blessing.fallCut()));
    EnchantingCues.play(this, player.location(), EnchantingDeclarations.CUE_FEATHER_LAND,
        FxArgs.builder().id("p", AdaptParticles.GUST.type()).integer("count", 4).build(), FxPriority.AMBIENT, player,
        (FxEmitter ignored) -> {
        });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    blessed.remove(e.player().uuid());
  }

  private record Blessing(long endsAt, double fallCut) {
  }

  @ConfigDescription("An enchant of 3 levels or more leaves you jumping higher and landing softer for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fewest levels an enchant must cost to bless you.", impact = "Higher values ask for bigger enchants.")
    int minimumCost = 3;
    @ConfigDoc(value = "Milliseconds the blessing lasts at levels 1, 2 and 3.", impact = "Higher values keep it longer.")
    long[] durationMillisByLevel = {30_000L, 45_000L, 60_000L};
    @ConfigDoc(value = "Jump Boost amplifier while blessed at levels 1, 2 and 3; 0 is Jump Boost I.", impact = "Higher values jump higher.")
    int[] jumpAmplifierByLevel = {0, 1, 1};
    @ConfigDoc(value = "Share of fall damage taken away while blessed at levels 1, 2 and 3.", impact = "Higher values land softer.")
    double[] fallCutByLevel = {0.3D, 0.5D, 0.7D};
  }
}
