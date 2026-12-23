package course.course_distributor.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import course.course_distributor.dto.EditProfileResponse;
import course.course_distributor.dto.FollowersResponse;
import course.course_distributor.dto.UserProfileResponse;
import course.course_distributor.entity.User;
import course.course_distributor.repository.UserRepository;

@Service
public class UserService {

    private final static Logger logger = LoggerFactory.getLogger(UserService.class);

    @Autowired
    private UserRepository userRepo;


    @Transactional(readOnly = true)
    public UserProfileResponse getUserProfile(String username){
        User user = userRepo.findByUsernameOrEmail(username, username).orElseThrow(()->new UsernameNotFoundException(username));
        return UserProfileResponse
                    .builder()
                    .id(user.getId())
                    .username(user.getUsername())
                    .name(user.getFirstName()+" "+user.getLastName())
                    .about(user.getAbout())
                    .followers(user.getFollowers().size())
                    .following(user.getFollowing().size())
                    .courseCount(user.getAuthoredCourses().size())
                    .profilePictureUrl(user.getProfilePictureUrl())
                    .build();
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getUserProfile(Long id, String username){
        User owner = userRepo.findByUsername(username).orElseThrow(()->new UsernameNotFoundException(username));
        User user = userRepo.findById(id).orElseThrow(()->new UsernameNotFoundException("User with id: "+id+" not  found"));
        return UserProfileResponse
                    .builder()
                    .id(user.getId())
                    .username(user.getUsername())
                    .name(user.getFirstName()+" "+user.getLastName())
                    .about(user.getAbout())
                    .followers(user.getFollowers().size())
                    .following(user.getFollowing().size())
                    .courseCount(user.getAuthoredCourses().size())
                    .isFollowedBy(user.getFollowers().contains(owner))
                    .profilePictureUrl(user.getProfilePictureUrl())
                    .build();
    }

    @Transactional(readOnly = true)
    public EditProfileResponse getEditProfile(String username){
        User user = userRepo.findByUsernameOrEmail(username, username).orElseThrow(()->new UsernameNotFoundException(username));
        return new EditProfileResponse(user.getFirstName(), user.getLastName(), user.getUsername(), user.getAbout());
    }

    @Transactional
    public EditProfileResponse editProfile(String usernameOrEmail, String firstName, String lastName, String username, String about, MultipartFile profilePicture)throws IOException{
        logger.info("++++Inside Edit Profile method++++++");
        User user = userRepo.findByUsernameOrEmail(usernameOrEmail, usernameOrEmail)
                            .orElseThrow(()->new UsernameNotFoundException(usernameOrEmail));
        if(profilePicture!=null){
            String fileName = UUID.randomUUID() + "_"+profilePicture.getOriginalFilename();
            Path path = Paths.get("uploads", fileName);

            Path uploadPath = Paths.get("uploads");

            if(!Files.exists(uploadPath)){
                Files.createDirectories(uploadPath);
            }

            Files.copy(profilePicture.getInputStream(), path);
            user.setProfilePictureUrl("/uploads/"+fileName);
        }
  
        user.setUsername(username);
        user.setFirstName(firstName);
        user.setLastName(lastName);
        user.setAbout(about);
        userRepo.save(user);

        return new EditProfileResponse(user.getUsername(), user.getFirstName()+" "+user.getLastName(), user.getAbout(), user.getProfilePictureUrl());

    }

    @Transactional
    public void followUser(String username, Long id){
        User followedUser = userRepo.findById(id).orElseThrow(()->new UsernameNotFoundException("User with id: "+id+" not found"));
        User user = userRepo.findByUsername(username).orElseThrow(()->new UsernameNotFoundException(username));
        user.getFollowing().add(followedUser);
        userRepo.save(user);
    }

    @Transactional
    public void unfollowUser(String username, Long id){
        User followedUser = userRepo.findById(id).orElseThrow(()->new UsernameNotFoundException("User with id: "+id+" not found"));
        User user = userRepo.findByUsername(username).orElseThrow(()->new UsernameNotFoundException(username));
        user.getFollowing().remove(followedUser);
        userRepo.save(user);
    }

    @Transactional(readOnly = true)
    public Set<FollowersResponse> getFollowers(Long id){
        User user = userRepo.findById(id).orElseThrow(()->new UsernameNotFoundException("User not found - "+id));
        return user.getFollowers().stream().map(this::toFollowersResponse).collect(Collectors.toSet());
    }

    @Transactional(readOnly = true)
    public Set<FollowersResponse> getFollowing(Long id){
        User user = userRepo.findById(id).orElseThrow(()->new UsernameNotFoundException("User not found - "+id));
        return user.getFollowing().stream().map(this::toFollowersResponse).collect(Collectors.toSet());
    }

    private FollowersResponse toFollowersResponse(User user){
        return FollowersResponse.builder().id(user.getId()).name(user.getUsername()).build();
    }

}
