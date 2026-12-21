package com.aulaquest.community.domain.port;

import com.aulaquest.community.domain.FeedFilter;
import com.aulaquest.community.domain.Post;
import org.springframework.data.domain.Page;

/** El listado de publicaciones de una cohorte. El orden lo da la pestaña y siempre termina en el id: las páginas son estables. */
public interface Feed {

	Page<Post> find(FeedFilter filter, int page, int size);
}
