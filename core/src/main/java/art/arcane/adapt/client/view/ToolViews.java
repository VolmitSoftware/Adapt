package art.arcane.adapt.client.view;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.engine.skill.LegacyContentNames;

import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.engine.mutation.tool.MutationTools;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.misc.ItemLooks;
import art.arcane.volmlib.util.localization.LanguageAudience;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Builds the {@link ToolView}s a viewer sees, with each tool's name in the viewer's locale. */
public final class ToolViews {
  private ToolViews() {
  }

  /** Every registered mutation tool, in registry order, under the adaptation page that hands it out. */
  public static List<ToolView> build(SkillRegistry registry, UUID viewer) {
    return LanguageAudience.call(viewer, () -> {
      List<ToolView> tools = new ArrayList<>();
      for (MutationTool<?> tool : MutationTools.all(registry)) {
        tools.add(view(tool));
      }
      return List.copyOf(tools);
    });
  }

  static ToolView view(MutationTool<?> tool) {
    return new ToolView(page(tool.owner()), tool.item().id().toString(), CatalogViews.plain(MutationTools.name(tool)), icon(tool),
        tool.requiredLevel());
  }

  /** The tool's item with its custom model data and its own sprite. */
  public static IconRef icon(MutationTool<?> tool) {
    Id id = tool.item().id();
    return new IconRef(tool.item().baseItem().toString(), ItemLooks.number(LegacyContentNames.of(id)), null, IconSprites.tool(id));
  }

  /** The adaptation whose page shows the tool: a signature's tool shows on the mutated adaptation it replaces. */
  static String page(Adaptation<?> owner) {
    return (owner instanceof Signature<?> signature
        ? signature.getSlot().pair().child(signature.getSlot().adaptationKey()) : owner.getId()).toString();
  }
}
