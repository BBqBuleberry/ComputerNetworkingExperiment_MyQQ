-- MyQQ C/S schema for SQLite 3 (executed automatically by the server on first start).
-- Keep this file UTF-8. The Java server loads the classpath copy at /sql/sqlite-schema.sql.

PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS UserState (
    Id INTEGER PRIMARY KEY,
    State TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS Star (
    Id INTEGER PRIMARY KEY,
    Star TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS BloodType (
    Id INTEGER PRIMARY KEY,
    BloodType TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS Users (
    Id INTEGER PRIMARY KEY CHECK (Id BETWEEN 1000 AND 999999999),
    LoginPwd TEXT NOT NULL,
    NickName TEXT NOT NULL,
    FaceId INTEGER NOT NULL DEFAULT 1 CHECK (FaceId BETWEEN 1 AND 8),
    Sex TEXT NOT NULL DEFAULT '保密' CHECK (Sex IN ('男', '女', '保密')),
    Age INTEGER NOT NULL DEFAULT 0 CHECK (Age BETWEEN 0 AND 120),
    Name TEXT,
    StarId INTEGER,
    BloodTypeId INTEGER,
    UserState INTEGER NOT NULL DEFAULT 3,
    UserIp TEXT,
    FOREIGN KEY (StarId) REFERENCES Star(Id),
    FOREIGN KEY (BloodTypeId) REFERENCES BloodType(Id),
    FOREIGN KEY (UserState) REFERENCES UserState(Id)
);

CREATE TABLE IF NOT EXISTS Friends (
    Id INTEGER PRIMARY KEY AUTOINCREMENT,
    HostId INTEGER NOT NULL,
    FriendId INTEGER NOT NULL,
    UNIQUE (HostId, FriendId),
    CHECK (HostId <> FriendId),
    FOREIGN KEY (HostId) REFERENCES Users(Id),
    FOREIGN KEY (FriendId) REFERENCES Users(Id)
);

CREATE TABLE IF NOT EXISTS Messages (
    Id INTEGER PRIMARY KEY AUTOINCREMENT,
    FromUserId INTEGER NOT NULL,
    ToUserId INTEGER NOT NULL,
    Message TEXT NOT NULL,
    MessageTime TEXT NOT NULL,
    CHECK (FromUserId <> ToUserId),
    FOREIGN KEY (FromUserId) REFERENCES Users(Id),
    FOREIGN KEY (ToUserId) REFERENCES Users(Id)
);

CREATE INDEX IF NOT EXISTS idx_friends_friend ON Friends(FriendId);
CREATE INDEX IF NOT EXISTS idx_messages_from_time ON Messages(FromUserId, ToUserId, MessageTime);
CREATE INDEX IF NOT EXISTS idx_messages_to_time ON Messages(ToUserId, FromUserId, MessageTime);
CREATE INDEX IF NOT EXISTS idx_users_nickname ON Users(NickName);

-- Lookup rows match the original report's idea of code tables.
INSERT OR IGNORE INTO UserState(Id, State) VALUES (1, '在线');
INSERT OR IGNORE INTO UserState(Id, State) VALUES (2, '忙碌');
INSERT OR IGNORE INTO UserState(Id, State) VALUES (3, '离线');

INSERT OR IGNORE INTO Star(Id, Star) VALUES (1, '白羊座');
INSERT OR IGNORE INTO Star(Id, Star) VALUES (2, '金牛座');
INSERT OR IGNORE INTO Star(Id, Star) VALUES (3, '双子座');
INSERT OR IGNORE INTO Star(Id, Star) VALUES (4, '巨蟹座');
INSERT OR IGNORE INTO Star(Id, Star) VALUES (5, '狮子座');
INSERT OR IGNORE INTO Star(Id, Star) VALUES (6, '处女座');
INSERT OR IGNORE INTO Star(Id, Star) VALUES (7, '天秤座');
INSERT OR IGNORE INTO Star(Id, Star) VALUES (8, '天蝎座');
INSERT OR IGNORE INTO Star(Id, Star) VALUES (9, '射手座');
INSERT OR IGNORE INTO Star(Id, Star) VALUES (10, '摩羯座');
INSERT OR IGNORE INTO Star(Id, Star) VALUES (11, '水瓶座');
INSERT OR IGNORE INTO Star(Id, Star) VALUES (12, '双鱼座');

INSERT OR IGNORE INTO BloodType(Id, BloodType) VALUES (1, 'A 型');
INSERT OR IGNORE INTO BloodType(Id, BloodType) VALUES (2, 'B 型');
INSERT OR IGNORE INTO BloodType(Id, BloodType) VALUES (3, 'AB 型');
INSERT OR IGNORE INTO BloodType(Id, BloodType) VALUES (4, 'O 型');
