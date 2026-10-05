/*
 * QAuxiliary - An Xposed module for QQ/TIM
 * Copyright (C) 2019-2023 QAuxiliary developers
 * https://github.com/cinit/QAuxiliary
 *
 * This software is non-free but opensource software: you can redistribute it
 * and/or modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3 of the License,
 * or any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * and eula along with this software.  If not, see
 * <https://www.gnu.org/licenses/>
 * <https://github.com/cinit/QAuxiliary/blob/master/LICENSE.md>.
 */

package com.tencent.qqnt.kernel.nativeinterface;

/**
 * Compile-time stub: 「龙梯」消息属性（群聊消息 21 号属性）。
 */
public class GroupDragonLadderAttr {

    public long dragonLadderId;

    public GroupDragonLadderAttr() {
    }

    public long getDragonLadderId() {
        return this.dragonLadderId;
    }

    public void setDragonLadderId(long dragonLadderId) {
        this.dragonLadderId = dragonLadderId;
    }
}
