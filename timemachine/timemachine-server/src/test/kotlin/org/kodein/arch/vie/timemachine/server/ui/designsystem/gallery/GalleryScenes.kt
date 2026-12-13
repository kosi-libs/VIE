package org.kodein.arch.vie.timemachine.server.ui.designsystem.gallery


/**
 * Every scene of the gallery, in the order they are rendered. A component's scene is added here in the
 * commit that adds the component, and removed in the one that deletes it.
 */
internal val GalleryScenes: List<GalleryScene> = listOf(
    ActionScene,
    RuleScene,
    IconActionScene,
    CopyActionScene,
    LinkActionScene,
    InspectorButtonScene,
    ChipScene,
    ChipClickableScene,
    SegmentedControlScene,
    ToggleChipScene,
    TabRowScene,
    SerialNameScene,
    SectionLabelScene,
    PaneHeaderScene,
    EmptyStateScene,
    CalloutScene,
    BannerScene,
    JsonViewerScene,
)
