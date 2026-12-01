package com.wikiforge.kernel.service;

import com.wikiforge.kernel.model.PageDO;
import com.wikiforge.kernel.model.PageLinkDO;
import com.wikiforge.kernel.model.PageVersionDO;

import java.util.List;

/** 一次查询的完整视图：页本体 + 版本历史 + 出链 + 反链 */
public record PageDetail(
        PageDO page,
        List<PageVersionDO> versions,
        List<PageLinkDO> outgoing,
        List<PageLinkDO> backlinks) {
}
