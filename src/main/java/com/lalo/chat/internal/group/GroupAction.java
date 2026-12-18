package com.lalo.chat.internal.group;

import com.lalo.chat.events.*;
import com.lalo.shared.*;
import java.util.*;

/** The rows of PRD 8.1. */
enum GroupAction {
    READ,
    SEND,
    CHANGE_OWN_MESSAGE,
    ADD,
    ADD_BACK_REMOVED,
    REMOVE,
    RENAME,
    LEAVE
}
