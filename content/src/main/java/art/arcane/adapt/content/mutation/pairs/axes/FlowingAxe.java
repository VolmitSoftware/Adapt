package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Axes leading Swords, third ability: axe hits build Blade Flow stacks at a smaller step than a sword's. */
public final class FlowingAxe extends PairAbility<FlowingAxe.Config> {
  private static final String SLOT = "flow";
  private final Map<UUID, Flow> flows = new ConcurrentHashMap<>();

  public FlowingAxe(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedPerStackByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().capByLevel, level), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit != null) {
      fire(hit.attacker(), hit.target(), hit.target().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    flows.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long now = System.currentTimeMillis();
    Flow old = flows.get(player.uuid());
    int held = old == null || old.until() < now ? 0 : old.stacks();
    int stacks = Math.min(byLevel(getConfig().capByLevel, use.level()), held + 1);
    flows.put(player.uuid(), new Flow(stacks, now + getConfig().windowMillis));
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ATTACK_SPEED,
        stacks * byLevel(getConfig().speedPerStackByLevel, use.level()), AttributeOperation.ADD_MULTIPLIED_BASE,
        getConfig().windowMillis / 50L);
    AxeFidelity.layer(player, AxesDeclarations.LAYER_FLOW_PIPS, stacks, (int) (getConfig().windowMillis / 50L));
    return Outcome.MISSED;
  }

  /** Stacks the player holds now. */
  int stacks(PlayerRef player) {
    Flow flow = flows.get(player.uuid());
    return flow == null || flow.until() < System.currentTimeMillis() ? 0 : flow.stacks();
  }

  private record Flow(int stacks, long until) {
  }

  @ConfigDescription("Axe hits build Blade Flow stacks of attack speed, at a smaller step than a sword's.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Attack speed added per stack at levels 1, 2 and 3, as a share of base speed.", impact = "Higher values speed a long fight up more.")
    double[] speedPerStackByLevel = {0.04D, 0.06D, 0.08D};
    @ConfigDoc(value = "Most stacks at levels 1, 2 and 3.", impact = "Higher values let the flow build further.")
    int[] capByLevel = {3, 4, 5};
    @ConfigDoc(value = "Milliseconds a stack holds after the last axe hit.", impact = "Higher values keep the flow between hits longer.")
    long windowMillis = 3_000L;
  }
}
