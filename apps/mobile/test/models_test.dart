import 'package:flutter_test/flutter_test.dart';
import 'package:wallora_mobile/core/models/models.dart';
import 'package:wallora_mobile/core/network/image_disk_cache.dart';

void main() {
  group('resolveApiUrl', () {
    test('相对路径拼接服务端地址', () {
      expect(resolveApiUrl('http://10.0.2.2:17080', '/files/a.jpg?exp=1&sig=x'), 'http://10.0.2.2:17080/files/a.jpg?exp=1&sig=x');
      expect(resolveApiUrl('http://10.0.2.2:17080/', '/files/a.jpg'), 'http://10.0.2.2:17080/files/a.jpg');
      expect(
        resolveApiUrl('http://192.168.0.100/wallora', '/api/v1/home-hero'),
        'http://192.168.0.100/wallora/api/v1/home-hero',
      );
    });

    test('绝对地址原样返回', () {
      expect(resolveApiUrl('http://10.0.2.2:17080', 'https://cdn.example.com/a.jpg'), 'https://cdn.example.com/a.jpg');
    });
  });

  group('图片磁盘缓存键', () {
    test('忽略签名参数，路径相同命中同一缓存', () {
      expect(
        ImageDiskCache.cacheKeyOf('http://192.168.0.100/wallora/files/images/a/thumb.jpg?exp=1&sig=abc'),
        'http://192.168.0.100/wallora/files/images/a/thumb.jpg',
      );
      expect(
        ImageDiskCache.cacheKeyOf('http://192.168.0.100/wallora/files/images/a/thumb.jpg?exp=2&sig=xyz'),
        ImageDiskCache.cacheKeyOf('http://192.168.0.100/wallora/files/images/a/thumb.jpg?exp=1&sig=abc'),
      );
    });
  });

  group('parseHexColor', () {
    test('支持带井号、无井号与缩写', () {
      expect(parseHexColor('#8CE8FF'), 0xFF8CE8FF);
      expect(parseHexColor('8ce8ff'), 0xFF8CE8FF);
      expect(parseHexColor('#abc'), 0xFFAABBCC);
    });

    test('非法输入返回 null', () {
      expect(parseHexColor(null), isNull);
      expect(parseHexColor(''), isNull);
      expect(parseHexColor('#12'), isNull);
      expect(parseHexColor('zzzzzz'), isNull);
    });
  });

  group('模型解析', () {
    test('ImageCard 字段与宽高比', () {
      final card = ImageCard.fromJson({
        'id': 81,
        'title': '星河霓虹',
        'author': 'Wallora',
        'width': 1080,
        'height': 1920,
        'ratio': 0.5625,
        'dominantColor': '#1B2A44',
        'categoryId': 75,
        'imageUrl': '/files/images/a.jpg?exp=1&sig=x',
      });
      expect(card.id, 81);
      expect(card.title, '星河霓虹');
      expect(card.aspectRatio, closeTo(0.5625, 0.0001));
      expect(card.categoryId, 75);
      expect(card.listImageUrl, '/files/images/a.jpg?exp=1&sig=x');
    });

    test('ImageCard 优先用缩略图并解析模糊占位，缺失时回退原图', () {
      final card = ImageCard.fromJson({
        'id': 82,
        'title': '雾中倒影',
        'width': 1024,
        'height': 1024,
        'ratio': 1.0,
        'imageUrl': '/files/images/82.png/original.png',
        'thumbUrl': '/files/images/82.png/thumb.jpg?exp=1&sig=t',
        'blurDataUrl': 'data:image/jpeg;base64,AAAA',
      });
      expect(card.thumbUrl, isNotNull);
      expect(card.listImageUrl, '/files/images/82.png/thumb.jpg?exp=1&sig=t');
      expect(card.blurDataUrl, 'data:image/jpeg;base64,AAAA');
    });

    test('ImagePage 解析分页', () {
      final page = ImagePage.fromJson({
        'items': [
          {'id': 1, 'title': 'A', 'width': 1080, 'height': 1920, 'ratio': 0.56, 'imageUrl': '/files/a.jpg'},
        ],
        'nextCursor': 'cursor-2',
        'hasMore': true,
      });
      expect(page.items, hasLength(1));
      expect(page.items.first.id, 1);
      expect(page.nextCursor, 'cursor-2');
      expect(page.hasMore, isTrue);
    });

    test('ImageDetail 解析标签与下载地址', () {
      final detail = ImageDetail.fromJson({
        'id': 2,
        'title': '极光',
        'width': 1080,
        'height': 1920,
        'ratio': 0.56,
        'attributionRequired': true,
        'imageUrl': '/files/images/2.jpg',
        'downloadUrl': '/files/images/2.jpg?download=1',
        'tags': [
          {'id': 3, 'name': '极光', 'type': 'subject'},
        ],
      });
      expect(detail.attributionRequired, isTrue);
      expect(detail.downloadUrl, '/files/images/2.jpg?download=1');
      expect(detail.tags.single.name, '极光');
      expect(detail.thumbUrl, isNull);
    });

    test('ImageDetail 解析缩略图与模糊占位，原图仍用于详情与下载', () {
      final detail = ImageDetail.fromJson({
        'id': 3,
        'title': '玻璃回廊',
        'width': 1024,
        'height': 1024,
        'ratio': 1.0,
        'attributionRequired': false,
        'imageUrl': '/files/images/3.png/original.png',
        'downloadUrl': '/files/images/3.png/original.png?download=1',
        'thumbUrl': '/files/images/3.png/thumb-960.jpg?exp=1&sig=t',
        'blurDataUrl': 'data:image/jpeg;base64,BBBB',
        'tags': [],
      });
      expect(detail.imageUrl, '/files/images/3.png/original.png');
      expect(detail.thumbUrl, '/files/images/3.png/thumb-960.jpg?exp=1&sig=t');
      expect(detail.downloadUrl, '/files/images/3.png/original.png?download=1');
      expect(detail.blurDataUrl, 'data:image/jpeg;base64,BBBB');
    });

    test('MeView 区分游客与注册用户', () {
      final guest = MeView.fromJson({'role': 'guest', 'permissions': []});
      expect(guest.isGuest, isTrue);
      expect(guest.displayName, '游客');

      final user = MeView.fromJson({
        'role': 'user',
        'userId': 12,
        'email': 'demo@example.com',
        'nickname': '小星',
        'permissions': [],
      });
      expect(user.isGuest, isFalse);
      expect(user.displayName, '小星');
    });
  });
}
