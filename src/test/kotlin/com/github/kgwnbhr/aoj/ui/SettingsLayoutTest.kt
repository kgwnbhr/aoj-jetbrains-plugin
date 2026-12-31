package com.github.kgwnbhr.aoj.ui

import com.github.kgwnbhr.aoj.settings.AojSettingsConfigurable
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextField
import java.awt.Component
import java.awt.Container
import java.awt.Point
import javax.swing.Scrollable
import javax.swing.SwingUtilities

class SettingsLayoutTest : BasePlatformTestCase() {
    override fun runInDispatchThread(): Boolean = false

    fun testSettingsFieldsStayWithinViewportWidth() {
        val configurable = AojSettingsConfigurable()
        try {
            SwingUtilities.invokeAndWait {
                val root = configurable.createComponent()
                assertTrue("Settings root should track viewport width", root is Scrollable && root.scrollableTracksViewportWidth)

                val viewportWidth = 560
                val scrollPane = JBScrollPane(root)
                scrollPane.setSize(viewportWidth, 640)
                layoutRecursively(scrollPane)

                val contentWidth = root.width
                assertTrue(
                    "Settings content width ($contentWidth) should not exceed viewport width ($viewportWidth)",
                    contentWidth <= viewportWidth,
                )

                val fields = mutableListOf<JBTextField>()
                collectComponents(root, JBTextField::class.java, fields)
                assertTrue("Expected text fields in settings", fields.isNotEmpty())

                for (field in fields) {
                    val topLeft = SwingUtilities.convertPoint(field, Point(0, 0), root)
                    val rightEdge = topLeft.x + field.width
                    assertTrue(
                        "TextField right edge ($rightEdge) overflows settings panel width ($contentWidth)",
                        rightEdge <= contentWidth,
                    )
                    assertTrue("TextField should have positive width", field.width >= 100)
                }

                val innerScrolls = mutableListOf<JBScrollPane>()
                collectComponents(root, JBScrollPane::class.java, innerScrolls)
                assertTrue("Expected template scroll pane in settings", innerScrolls.isNotEmpty())
                for (sp in innerScrolls) {
                    val topLeft = SwingUtilities.convertPoint(sp, Point(0, 0), root)
                    val rightEdge = topLeft.x + sp.width
                    assertTrue(
                        "Inner scroll pane right edge ($rightEdge) overflows settings panel width ($contentWidth)",
                        rightEdge <= contentWidth,
                    )
                }
            }
        } finally {
            SwingUtilities.invokeAndWait {
                configurable.disposeUIResources()
            }
        }
    }

    private fun layoutRecursively(c: Component) {
        c.doLayout()
        if (c is Container) {
            for (child in c.components) {
                layoutRecursively(child)
            }
        }
        c.validate()
    }

    private fun <T : Component> collectComponents(root: Component, clazz: Class<T>, out: MutableList<T>) {
        if (clazz.isInstance(root)) out.add(clazz.cast(root))
        if (root is Container) {
            for (child in root.components) {
                collectComponents(child, clazz, out)
            }
        }
    }
}
