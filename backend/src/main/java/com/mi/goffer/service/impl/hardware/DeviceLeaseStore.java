package com.mi.goffer.service.impl.hardware;

import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.dto.req.HardwareControlReqDTO;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static com.mi.goffer.common.constant.RedisCacheConstant.USER_TOKEN_KEY;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/22
 * @Description: Redis 双向设备独占与控制凭证校验
 */
@Component
@RequiredArgsConstructor
public class DeviceLeaseStore {

    private static final String PREFIX = "goffer:hardware:";
    private static final String ONLINE = PREFIX + "online:";
    private static final String DEVICE = PREFIX + "device:";
    private static final String USER = PREFIX + "user:";

    /**
     * 用户键保存占用设备，设备键保存控制信息。接管必须匹配旧采集编号并分配新编号。
     */
    private static final DefaultRedisScript<String> CONTROL = new DefaultRedisScript<>("""
            local user, device, online, login = KEYS[1], KEYS[2], KEYS[3], KEYS[4]
            local op, uid, id, secret, expected, nextId, now, token, session = unpack(ARGV)
            if redis.call('GET', login) ~= token then return 'AUTH' end
            local owned = redis.call('GET', user)
            local owner = redis.call('HGET', device, 'owner')
            local current = redis.call('HGET', device, 'collection')
            local same = owned == id and owner == uid
            local bound = redis.call('HGET', device, 'session') or ''
            if owner and bound ~= session and not (op == 'takeover' and bound == '') then return 'STALE' end
            local controls = same and redis.call('HGET', device, 'control') == secret
            if op == 'connect' then
                if controls then return current end
                if owned or owner then return 'BUSY' end
            elseif op == 'takeover' then
                if not same or expected ~= current then return 'STALE' end
            elseif not controls or expected ~= current then
                return 'STALE'
            elseif op == 'release' then
                redis.call('DEL', user, device)
                return current
            elseif op == 'renew' then
                redis.call('EXPIRE', user, 60)
                redis.call('EXPIRE', device, 60)
                return current
            else
                return 'STALE'
            end
            if redis.call('EXISTS', online) == 0 then return 'OFFLINE' end
            redis.call('SET', user, id, 'EX', 60)
            redis.call('HSET', device, 'owner', uid, 'control', secret, 'collection', nextId, 'start', now, 'session', session)
            redis.call('EXPIRE', device, 60)
            return nextId
            """, String.class);

    private final StringRedisTemplate redis;

    /**
     * 仅供服务端校验的采集快照，不向客户端返回占用者身份。
     */
    @Getter
    @AllArgsConstructor
    public static class Lease {

        /**
         * 占用者编号，空闲时为 null。
         */
        private final String owner;

        /**
         * 采集编号。
         */
        private final String collectionId;

        /**
         * 本次采集开始时间（毫秒）。
         */
        private final long startedAt;

        /**
         * 关联面试，独立监测为 null。
         */
        private final Long sessionId;

        public boolean matches(String userId, String id) {
            return userId.equals(owner) && id.equals(collectionId);
        }
    }

    public void heartbeat(String id) {
        redis.opsForValue().set(ONLINE + id, "1", Duration.ofSeconds(30));
    }

    public String ownedDevice(String userId) {
        return redis.opsForValue().get(USER + userId);
    }

    public void offline(String id) {
        redis.delete(ONLINE + id);
    }

    public boolean online(String id) {
        return Boolean.TRUE.equals(redis.hasKey(ONLINE + id));
    }

    /**
     * 以一次 HMGET 读取同一代采集任务，不读取控制凭证。
     */
    public Lease state(String id) {
        List<String> fields = redis.<String, String>opsForHash().multiGet(DEVICE + id, List.of("owner", "collection", "start", "session"));
        return new Lease(fields.get(0), fields.get(1), fields.get(2) == null ? 0 : Long.parseLong(fields.get(2)),
                fields.get(3) == null || fields.get(3).isEmpty() ? null : Long.valueOf(fields.get(3)));
    }

    public String control(String op, String userId, String token, String id, HardwareControlReqDTO request) {
        String result = redis.execute(CONTROL, List.of(USER + userId, DEVICE + id, ONLINE + id, USER_TOKEN_KEY + userId),
                op, userId, id, request.getControlId().toString(), String.valueOf(request.getCollectionId()),
                UUID.randomUUID().toString(), String.valueOf(System.currentTimeMillis()), token,
                request.getSessionId() == null ? "" : request.getSessionId().toString());
        if (result == null) {
            throw new ClientException("设备连接暂不可用");
        }
        return switch (result) {
            case "BUSY" -> throw new ClientException("设备或账号已连接，请刷新列表");
            case "OFFLINE" -> throw new ClientException("设备已离线");
            case "AUTH", "STALE" -> throw new ClientException("当前控制权已失效，请刷新列表");
            default -> result;
        };
    }

    /**
     * 结束或补偿时只释放指定任务，避免延迟请求误删新的占用。
     */
    public void releaseTask(String userId, String deviceId, String collectionId) {
        redis.execute(new DefaultRedisScript<>("""
                if redis.call('GET', KEYS[1]) == ARGV[1] and redis.call('HGET', KEYS[2], 'owner') == ARGV[2]
                    and redis.call('HGET', KEYS[2], 'collection') == ARGV[3] then
                    return redis.call('DEL', KEYS[1], KEYS[2])
                end
                return 0
                """, Long.class), List.of(USER + userId, DEVICE + deviceId), deviceId, userId, collectionId);
    }

    /**
     * 退出登录只清理仍属于该用户的设备。
     */
    public void releaseOnLogout(String userId) {
        String id = redis.opsForValue().get(USER + userId);
        if (id != null) {
            redis.execute(new DefaultRedisScript<>("""
                    if redis.call('GET', KEYS[1]) == ARGV[1] and redis.call('HGET', KEYS[2], 'owner') == ARGV[2] then
                        return redis.call('DEL', KEYS[1], KEYS[2])
                    end
                    return 0
                    """, Long.class), List.of(USER + userId, DEVICE + id), id, userId);
        }
    }
}
