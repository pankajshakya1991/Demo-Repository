package com.jaadu.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class AgentRegistryTest {
    @Test
    fun routesPlanningRequestsToPlanner() {
        assertEquals("planner", AgentRegistry.select("Make a roadmap with steps").id)
    }

    @Test
    fun routesSoftwareRequestsToDeveloper() {
        assertEquals("developer", AgentRegistry.select("Fix this Kotlin compile error").id)
    }

    @Test
    fun routesFactComparisonRequestsToResearch() {
        assertEquals("research", AgentRegistry.select("Compare and verify these facts").id)
    }

    @Test
    fun routesMemoryRequestsToMemoryAgent() {
        assertEquals("memory", AgentRegistry.select("Remember this information").id)
    }

    @Test
    fun usesHeadAgentForGeneralChat() {
        assertEquals("head", AgentRegistry.select("Hello JAADU").id)
    }

    @Test
    fun recognizesExplicitCollaborationRequests() {
        assertEquals(true, AgentRegistry.shouldCollaborate("Use the JAADU agent team"))
        assertEquals(4, AgentRegistry.collaborationTeam().size)
    }
}
