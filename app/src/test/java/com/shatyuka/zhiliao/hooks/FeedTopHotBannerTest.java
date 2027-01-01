package com.shatyuka.zhiliao.hooks;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class FeedTopHotBannerTest {
    public static class Response { public Object data; }
    static final class Feed extends Response {}
    static final class Account extends Response {}
    static final class Hot {}

    private static void refresh(Response response) throws Exception {
        Field field = Response.class.getField("data");
        FeedTopHotBanner.filter(response, Feed.class, field, Hot.class);
    }

    @Test
    public void accountDataIsNeverFiltered() throws Exception {
        Account account = new Account();
        account.data = new ArrayList<>(List.of(new Hot(), "session"));
        refresh(account);
        assertEquals(2, ((List<?>) account.data).size());
        refresh(null);
    }

    @Test
    public void onlyLeadingHotIsRemoved() throws Exception {
        Feed feed = new Feed();
        Hot hot = new Hot();
        feed.data = new ArrayList<>(List.of(hot, "answer", hot));
        refresh(feed);
        assertEquals(List.of("answer", hot), feed.data);
    }

    @Test
    public void nonLeadingHotIsKept() throws Exception {
        Feed feed = new Feed();
        Hot hot = new Hot();
        feed.data = new ArrayList<>(List.of("answer", hot));
        refresh(feed);
        assertEquals(List.of("answer", hot), feed.data);
    }

    @Test
    public void unusualListsAreLeftAlone() throws Exception {
        Feed feed = new Feed();
        refresh(feed);
        for (Object value : List.of("changed type", List.of(), List.of(new Hot()))) {
            feed.data = value;
            refresh(feed);
            assertSame(value, feed.data);
        }
    }
}
