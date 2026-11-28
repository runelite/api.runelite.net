/*
 * Copyright (c) 2018, Adam <Adam@sigterm.info>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.http.service.chat;

import com.google.gson.reflect.TypeToken;
import java.time.Duration;
import java.util.Map;
import net.runelite.http.api.RuneLiteAPI;
import net.runelite.http.service.util.redis.RedisPool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import redis.clients.jedis.Jedis;

@Service
public class ChatService
{
	private static final Duration EXPIRE = Duration.ofMinutes(2);
	private static final TypeToken<Map<String, Object>> MAP_TYPE = new TypeToken<>()
	{
	};

	private final RedisPool jedisPool;

	@Autowired
	public ChatService(RedisPool jedisPool)
	{
		this.jedisPool = jedisPool;
	}

	public Map<String, Object> get(String name, String keyName)
	{
		String value;
		try (Jedis jedis = jedisPool.getResource())
		{
			value = jedis.get("chat." + name + "." + keyName);
		}

		return value == null ? null : RuneLiteAPI.GSON.fromJson(value, MAP_TYPE.getType());
	}

	public void set(String name, String keyName, Map<String, Object> map)
	{
		try (Jedis jedis = jedisPool.getResource())
		{
			jedis.setex("chat." + name + "." + keyName, (int) EXPIRE.getSeconds(), RuneLiteAPI.GSON.toJson(map));
		}
	}
}
