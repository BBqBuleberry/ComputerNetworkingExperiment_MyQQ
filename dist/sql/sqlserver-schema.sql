-- MyQQ C/S schema for Microsoft SQL Server 2012 or newer.
-- Run this script once in SQL Server Management Studio.
-- The Java demo was tested with SQLite only; see docs/02 for SQL Server setup.

IF DB_ID(N'MyQQ') IS NULL
    CREATE DATABASE MyQQ;
GO

USE MyQQ;
GO

IF OBJECT_ID(N'dbo.UserState', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.UserState (
        Id INT NOT NULL PRIMARY KEY,
        State NVARCHAR(50) NOT NULL
    );
END;
GO

IF OBJECT_ID(N'dbo.Star', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.Star (
        Id INT NOT NULL PRIMARY KEY,
        Star NVARCHAR(50) NOT NULL
    );
END;
GO

IF OBJECT_ID(N'dbo.BloodType', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BloodType (
        Id INT NOT NULL PRIMARY KEY,
        BloodType NVARCHAR(50) NOT NULL
    );
END;
GO

IF OBJECT_ID(N'dbo.Users', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.Users (
        Id INT NOT NULL PRIMARY KEY
            CHECK (Id BETWEEN 1000 AND 999999999),
        LoginPwd NVARCHAR(255) NOT NULL,
        NickName NVARCHAR(50) NOT NULL,
        FaceId INT NOT NULL
            CONSTRAINT DF_Users_FaceId DEFAULT (1)
            CHECK (FaceId BETWEEN 1 AND 8),
        Sex NVARCHAR(10) NOT NULL
            CONSTRAINT DF_Users_Sex DEFAULT (N'保密')
            CHECK (Sex IN (N'男', N'女', N'保密')),
        Age INT NOT NULL
            CONSTRAINT DF_Users_Age DEFAULT (0)
            CHECK (Age BETWEEN 0 AND 120),
        Name NVARCHAR(50) NULL,
        StarId INT NULL,
        BloodTypeId INT NULL,
        UserState INT NOT NULL
            CONSTRAINT DF_Users_UserState DEFAULT (3),
        UserIp NVARCHAR(45) NULL,
        CONSTRAINT FK_Users_Star FOREIGN KEY (StarId) REFERENCES dbo.Star(Id),
        CONSTRAINT FK_Users_BloodType FOREIGN KEY (BloodTypeId) REFERENCES dbo.BloodType(Id),
        CONSTRAINT FK_Users_UserState FOREIGN KEY (UserState) REFERENCES dbo.UserState(Id)
    );
END;
GO

IF OBJECT_ID(N'dbo.Friends', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.Friends (
        Id INT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        HostId INT NOT NULL,
        FriendId INT NOT NULL,
        CONSTRAINT UQ_Friends_Host_Friend UNIQUE (HostId, FriendId),
        CONSTRAINT CK_Friends_NotSelf CHECK (HostId <> FriendId),
        CONSTRAINT FK_Friends_Host FOREIGN KEY (HostId) REFERENCES dbo.Users(Id),
        CONSTRAINT FK_Friends_Friend FOREIGN KEY (FriendId) REFERENCES dbo.Users(Id)
    );
END;
GO

IF OBJECT_ID(N'dbo.Messages', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.Messages (
        Id INT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        FromUserId INT NOT NULL,
        ToUserId INT NOT NULL,
        Message NVARCHAR(2000) NOT NULL,
        MessageTime DATETIME2(3) NOT NULL,
        CONSTRAINT CK_Messages_NotSelf CHECK (FromUserId <> ToUserId),
        CONSTRAINT FK_Messages_From FOREIGN KEY (FromUserId) REFERENCES dbo.Users(Id),
        CONSTRAINT FK_Messages_To FOREIGN KEY (ToUserId) REFERENCES dbo.Users(Id)
    );
END;
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_Friends_Friend' AND object_id = OBJECT_ID(N'dbo.Friends'))
    CREATE INDEX IX_Friends_Friend ON dbo.Friends(FriendId);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_Messages_From_Time' AND object_id = OBJECT_ID(N'dbo.Messages'))
    CREATE INDEX IX_Messages_From_Time ON dbo.Messages(FromUserId, ToUserId, MessageTime);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_Messages_To_Time' AND object_id = OBJECT_ID(N'dbo.Messages'))
    CREATE INDEX IX_Messages_To_Time ON dbo.Messages(ToUserId, FromUserId, MessageTime);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_Users_NickName' AND object_id = OBJECT_ID(N'dbo.Users'))
    CREATE INDEX IX_Users_NickName ON dbo.Users(NickName);
GO

IF NOT EXISTS (SELECT 1 FROM dbo.UserState WHERE Id = 1) INSERT INTO dbo.UserState(Id, State) VALUES (1, N'在线');
IF NOT EXISTS (SELECT 1 FROM dbo.UserState WHERE Id = 2) INSERT INTO dbo.UserState(Id, State) VALUES (2, N'忙碌');
IF NOT EXISTS (SELECT 1 FROM dbo.UserState WHERE Id = 3) INSERT INTO dbo.UserState(Id, State) VALUES (3, N'离线');
GO

IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 1) INSERT INTO dbo.Star(Id, Star) VALUES (1, N'白羊座');
IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 2) INSERT INTO dbo.Star(Id, Star) VALUES (2, N'金牛座');
IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 3) INSERT INTO dbo.Star(Id, Star) VALUES (3, N'双子座');
IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 4) INSERT INTO dbo.Star(Id, Star) VALUES (4, N'巨蟹座');
IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 5) INSERT INTO dbo.Star(Id, Star) VALUES (5, N'狮子座');
IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 6) INSERT INTO dbo.Star(Id, Star) VALUES (6, N'处女座');
IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 7) INSERT INTO dbo.Star(Id, Star) VALUES (7, N'天秤座');
IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 8) INSERT INTO dbo.Star(Id, Star) VALUES (8, N'天蝎座');
IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 9) INSERT INTO dbo.Star(Id, Star) VALUES (9, N'射手座');
IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 10) INSERT INTO dbo.Star(Id, Star) VALUES (10, N'摩羯座');
IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 11) INSERT INTO dbo.Star(Id, Star) VALUES (11, N'水瓶座');
IF NOT EXISTS (SELECT 1 FROM dbo.Star WHERE Id = 12) INSERT INTO dbo.Star(Id, Star) VALUES (12, N'双鱼座');
GO

IF NOT EXISTS (SELECT 1 FROM dbo.BloodType WHERE Id = 1) INSERT INTO dbo.BloodType(Id, BloodType) VALUES (1, N'A 型');
IF NOT EXISTS (SELECT 1 FROM dbo.BloodType WHERE Id = 2) INSERT INTO dbo.BloodType(Id, BloodType) VALUES (2, N'B 型');
IF NOT EXISTS (SELECT 1 FROM dbo.BloodType WHERE Id = 3) INSERT INTO dbo.BloodType(Id, BloodType) VALUES (3, N'AB 型');
IF NOT EXISTS (SELECT 1 FROM dbo.BloodType WHERE Id = 4) INSERT INTO dbo.BloodType(Id, BloodType) VALUES (4, N'O 型');
GO
