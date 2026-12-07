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

import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.Before;
import org.junit.Test;
import org.sakaiproject.tool.api.Session;
import org.sakaiproject.tool.api.SessionManager;
import org.sakaiproject.user.api.User;
import org.sakaiproject.user.api.UserDirectoryService;
import org.sakaiproject.user.api.UserEdit;
import org.sakaiproject.user.api.UserLockedException;
import org.sakaiproject.user.api.UserPermissionException;

public class SakaiScriptUserEditLockTest {
    private final SakaiScript service = new SakaiScript();
    private final UserDirectoryService users = mock(UserDirectoryService.class);

    @Before
    public void setUp() throws Exception {
        SessionManager sessions = mock(SessionManager.class);
        when(sessions.getSession("session")).thenReturn(mock(Session.class));
        service.setSessionManager(sessions);
        service.setUserDirectoryService(users);

        User user = mock(User.class);
        when(user.getId()).thenReturn("user-id");
        when(users.getUserByEid("user")).thenReturn(user);
    }

    @Test
    public void failedRemovalReleasesTheActiveEdit() throws Exception {
        UserEdit edit = mock(UserEdit.class);
        when(edit.isActiveEdit()).thenReturn(true);
        when(users.editUser("user-id")).thenReturn(edit);
        doThrow(new UserPermissionException("caller", "user.del", "user-id")).when(users).removeUser(edit);

        assertTrue(service.removeUser("session", "user").startsWith(UserPermissionException.class.getName()));
        verify(users).cancelEdit(edit);
    }

    @Test
    public void failedEditLookupReturnsTheOriginalErrorWithoutCancellingAnEdit() throws Exception {
        when(users.editUser("user-id")).thenThrow(new UserLockedException("user-id"));

        String result = service.changeUserEmail("session", "user", "user@example.org");

        assertTrue(result.startsWith(UserLockedException.class.getName()));
        verify(users, never()).cancelEdit(any());
    }
}
