/*
 * Copyright (c) 2026 The Apereo Foundation
 *
 * Licensed under the Educational Community License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://opensource.org/licenses/ecl2
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.sakaiproject.webservices;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;
import org.mockito.InOrder;
import org.sakaiproject.authz.api.SecurityService;
import org.sakaiproject.site.api.Site;
import org.sakaiproject.site.api.SitePage;
import org.sakaiproject.site.api.SiteService;
import org.sakaiproject.site.api.ToolConfiguration;
import org.sakaiproject.sitemanage.api.SiteManageService;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.api.SessionManager;

public class SakaiScriptCopySiteContentTest {
    private SakaiScript service;
    private Site source;
    private Site destination;
    private SiteService siteService;
    private SiteManageService siteManageService;
    private SecurityService securityService;

    @Before
    public void setUp() throws Exception {
        service = new SakaiScript();
        SessionManager sessionManager = mock(SessionManager.class);
        Session session = mock(Session.class);
        when(sessionManager.getSession("session")).thenReturn(session);
        when(session.getUserId()).thenReturn("admin");
        securityService = mock(SecurityService.class);
        when(securityService.isSuperUser("admin")).thenReturn(true);
        siteService = mock(SiteService.class);
        source = mock(Site.class);
        destination = mock(Site.class);
        when(siteService.getSite("source")).thenReturn(source);
        when(siteService.getSite("destination")).thenReturn(destination);
        SitePage page = mock(SitePage.class);
        ToolConfiguration lessons = mock(ToolConfiguration.class);
        when(lessons.getToolId()).thenReturn("sakai.lessonbuildertool");
        ToolConfiguration lti = mock(ToolConfiguration.class);
        when(lti.getToolId()).thenReturn("sakai.basiclti");
        when(page.getTools()).thenReturn(List.of(lessons, lti, lti));
        when(source.getPages()).thenReturn(List.of(page));
        siteManageService = mock(SiteManageService.class);
        service.setSessionManager(sessionManager);
        service.setSecurityService(securityService);
        service.setSiteService(siteService);
        service.setSiteManageService(siteManageService);
    }

    @Test
    public void importsAllSourceToolTypesSynchronouslyWithCleanup() throws Exception {
        assertEquals("success", service.copySiteContent("session", "source", "destination"));

        Map<String, List<String>> imports = Map.of(
                "sakai.lessonbuildertool", List.of("source"),
                "sakai.basiclti", List.of("source"));
        verify(siteManageService).importToolsIntoSite(eq(destination),
                argThat(tools -> tools.size() == 2 && tools.containsAll(imports.keySet())),
                eq(imports), eq(Collections.emptyMap()),
                eq(Collections.emptyMap()), eq(true));
        verify(siteService, never()).save(any());
        verify(siteManageService, never()).importToolContent(anyString(), any(), anyBoolean());
        verify(siteManageService, never()).importToolsIntoSiteThread(any(), any(), any(), any(), any(), anyBoolean());
    }

    @Test
    public void copiesGradebookSettingsWithoutAddingOptionsForOtherTools() {
        SitePage existingPage = source.getPages().get(0);
        SitePage gradebookPage = mock(SitePage.class);
        ToolConfiguration gradebook = mock(ToolConfiguration.class);
        when(gradebook.getToolId()).thenReturn("sakai.gradebookng");
        when(gradebookPage.getTools()).thenReturn(List.of(gradebook));
        when(source.getPages()).thenReturn(List.of(existingPage, gradebookPage));

        assertEquals("success", service.copySiteContent("session", "source", "destination"));

        Map<String, List<String>> imports = Map.of(
                "sakai.lessonbuildertool", List.of("source"),
                "sakai.basiclti", List.of("source"),
                "sakai.gradebookng", List.of("source"));
        Map<String, Map<String, List<String>>> options = Map.of(
                "sakai.gradebookng", Map.of("source", List.of("copy.settings")));
        verify(siteManageService).importToolsIntoSite(eq(destination),
                argThat(tools -> tools.size() == 3 && tools.containsAll(imports.keySet())),
                eq(imports), eq(Collections.emptyMap()), eq(options), eq(true));
    }

    @Test
    public void restoresEachLtiTitleByPlacementIdOnTheFreshlyImportedSite() throws Exception {
        ToolConfiguration first = placement("lti-a", "Publisher tool", "Publisher page", true);
        ToolConfiguration second = placement("lti-b", "Library tool", "Library page", false);
        ToolConfiguration third = placement("lti-c", "Writing tool", "Writing page", true);
        when(destination.getTools("sakai.basiclti")).thenReturn(List.of(first, second, third));

        Site importedSite = mock(Site.class);
        ToolConfiguration importedFirst = placement("lti-a", "Wrong", "Wrong", false);
        ToolConfiguration importedSecond = placement("lti-b", "Wrong", "Wrong", true);
        ToolConfiguration importedThird = placement("lti-c", "Wrong", "Wrong", false);
        when(importedSite.getTool("lti-a")).thenReturn(importedFirst);
        when(importedSite.getTool("lti-b")).thenReturn(importedSecond);
        when(importedSite.getTool("lti-c")).thenReturn(importedThird);
        doAnswer(invocation -> {
            // The importer mutates the original edit and saves a site containing new Lessons navigation.
            for (ToolConfiguration tool : List.of(first, second, third)) {
                when(tool.getTitle()).thenReturn("Overwritten tool");
                when(tool.getContainingPage().getTitle()).thenReturn("Overwritten page");
                when(tool.getContainingPage().getTitleCustom()).thenReturn(false);
            }
            when(siteService.getSite("destination")).thenReturn(importedSite);
            return null;
        }).when(siteManageService).importToolsIntoSite(eq(destination), any(), any(), any(), any(), eq(true));

        assertEquals("success", service.copySiteContent("session", "source", "destination"));

        InOrder order = inOrder(siteManageService, siteService, importedFirst, importedSecond, importedThird);
        order.verify(siteManageService).importToolsIntoSite(eq(destination), any(), any(), any(), any(), eq(true));
        order.verify(siteService).getSite("destination");
        order.verify(importedFirst).setTitle("Publisher tool");
        order.verify(importedSecond).setTitle("Library tool");
        order.verify(importedThird).setTitle("Writing tool");
        order.verify(siteService).save(importedSite);
        verify(importedFirst.getContainingPage()).setTitle("Publisher page");
        verify(importedFirst.getContainingPage()).setTitleCustom(true);
        verify(importedSecond.getContainingPage()).setTitle("Library page");
        verify(importedSecond.getContainingPage()).setTitleCustom(false);
        verify(importedThird.getContainingPage()).setTitle("Writing page");
        verify(importedThird.getContainingPage()).setTitleCustom(true);
        verify(siteService, never()).save(destination);
    }

    @Test
    public void reportsMissingLtiPlacementInsteadOfSavingTheOriginalSite() throws Exception {
        ToolConfiguration missing = placement("missing-lti", "Tool", "Page", true);
        when(destination.getTools("sakai.basiclti")).thenReturn(List.of(missing));
        Site importedSite = mock(Site.class);
        doAnswer(invocation -> {
            when(siteService.getSite("destination")).thenReturn(importedSite);
            return null;
        }).when(siteManageService).importToolsIntoSite(eq(destination), any(), any(), any(), any(), eq(true));

        assertTrue(service.copySiteContent("session", "source", "destination")
                .contains("LTI placement missing after content import: missing-lti"));
        verify(siteService, never()).save(any());
    }

    private ToolConfiguration placement(String id, String toolTitle, String pageTitle, boolean custom) {
        ToolConfiguration tool = mock(ToolConfiguration.class);
        SitePage page = mock(SitePage.class);
        when(tool.getId()).thenReturn(id);
        when(tool.getTitle()).thenReturn(toolTitle);
        when(tool.getContainingPage()).thenReturn(page);
        when(page.getTitle()).thenReturn(pageTitle);
        when(page.getTitleCustom()).thenReturn(custom);
        return tool;
    }

    @Test
    public void rejectsNonAdminWithoutImporting() {
        when(securityService.isSuperUser("admin")).thenReturn(false);
        assertTrue(service.copySiteContent("session", "source", "destination").contains("Permission denied"));
        verify(siteManageService, never()).importToolsIntoSite(any(), any(), any(), any(), any(), anyBoolean());
    }
}
