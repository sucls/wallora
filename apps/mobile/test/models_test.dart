import 'package:flutter_test/flutter_test.dart';
import 'package:wallora_mobile/core/models/models.dart';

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
